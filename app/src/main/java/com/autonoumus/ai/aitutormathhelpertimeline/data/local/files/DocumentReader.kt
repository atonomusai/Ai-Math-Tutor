package com.autonoumus.ai.aitutormathhelpertimeline.data.local.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.text.HtmlCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.autonoumus.ai.aitutormathhelpertimeline.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.book.BookContext
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads the text of a document the student picked. Runs on the phone:
 * - plain text, CSV, Markdown, code: read directly
 * - Word (.docx): text taken from the file's XML
 * - PDF: the text stored in the PDF (fast, PdfBox); pages with no text (scans) are drawn and read
 *   with ML Kit text recognition, up to [MAX_OCR_PAGES] of them
 * PDF pages are separated by [BookContext.PAGE_BREAK] so answers can name page numbers.
 * Main-safe: the work runs on the IO dispatcher. [read] returns null when nothing readable was found.
 */
@Singleton
class DocumentReader @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    /** The file's name as the picker shows it. */
    suspend fun displayName(uri: Uri): String = withContext(io) { nameOf(uri) }

    /**
     * The document's text, at most [maxChars] characters and [maxPages] PDF pages, or null when it
     * can't be read. Tool forms use the small defaults (the text goes into the form); File Upload
     * reads books page by page with [readPages] instead.
     * [pageBreaks]: keep [BookContext.PAGE_BREAK] between PDF pages; otherwise a blank line.
     */
    suspend fun read(
        uri: Uri,
        maxChars: Int = MAX_CHARS,
        maxPages: Int = MAX_PDF_PAGES,
        pageBreaks: Boolean = false,
    ): String? = withContext(io) {
        readNow(uri, maxChars, maxPages)?.let { if (pageBreaks) it else it.replace(BookContext.PAGE_BREAK.toString(), "\n\n") }
    }

    private fun nameOf(uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment ?: "document"

    private fun readNow(uri: Uri, maxChars: Int, maxPages: Int): String? = runCatching {
        val name = nameOf(uri).lowercase()
        val type = context.contentResolver.getType(uri).orEmpty()
        val text = when {
            type == "application/pdf" || name.endsWith(".pdf") -> readPdf(uri, maxChars, maxPages)
            name.endsWith(".docx") || type.contains("wordprocessingml") -> readDocx(uri)
            type.startsWith("text/") || TEXT_EXTENSIONS.any { name.endsWith(it) } -> readPlain(uri, maxChars)
            else -> null
        }
        // trim() would also drop a leading page break (empty cover page) and shift every page number.
        text?.replace(Regex("[ \\t]+"), " ")?.replace(Regex("\\n{3,}"), "\n\n")?.trim { it == ' ' || it == '\n' || it == '\r' }
            ?.take(maxChars)?.takeIf { t -> t.any { !it.isWhitespace() } }
    }.getOrNull()

    private fun readPlain(uri: Uri, maxChars: Int): String? =
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
            val out = StringBuilder()
            val buffer = CharArray(64 * 1024)
            while (out.length < maxChars) {
                val count = reader.read(buffer)
                if (count <= 0) break
                out.append(buffer, 0, count)
            }
            out.takeIf { it.isNotEmpty() }?.toString()
        }

    private fun readDocx(uri: Uri): String? =
        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zip ->
                generateSequence { zip.nextEntry }.firstOrNull { it.name == "word/document.xml" } ?: return null
                val xml = zip.readBytes().toString(Charsets.UTF_8)
                val marked = xml.replace("</w:p>", "\n").replace(Regex("<w:tab/>"), "\t")
                val plain = marked.replace(Regex("<[^>]+>"), "")
                HtmlCompat.fromHtml(plain.replace("\n", "<br>"), HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
            }
        }

    private fun readPdf(uri: Uri, maxChars: Int, maxPages: Int): String? {
        // Both readers need a seekable file, so copy the document to the cache first.
        val copy = File(context.cacheDir, "upload.pdf")
        context.contentResolver.openInputStream(uri)?.use { input -> copy.outputStream().use { input.copyTo(it) } }
            ?: return null
        try {
            val pages = textLayer(copy, maxChars, maxPages) ?: mutableListOf()
            // Scanned pages; if Android can't draw this PDF, keep the text already read.
            runCatching { ocrMissingPages(copy, pages, maxChars, maxPages) }
            return pages.joinToString(BookContext.PAGE_BREAK.toString())
        } finally {
            copy.delete()
        }
    }

    /** Text stored in each PDF page (empty for scanned pages), or null if PdfBox can't open the file. */
    private fun textLayer(file: File, maxChars: Int, maxPages: Int): MutableList<String>? = runCatching {
        PDFBoxResourceLoader.init(context)
        PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            val stripper = PDFTextStripper()
            val out = ArrayList<String>()
            var total = 0
            for (page in 1..minOf(doc.numberOfPages, maxPages)) {
                stripper.startPage = page
                stripper.endPage = page
                val text = stripper.getText(doc).trim()
                out.add(text)
                total += text.length
                if (total >= maxChars) break
            }
            out
        }
    }.getOrNull()

    /** Reads pages that have no stored text (scans) with ML Kit, up to [MAX_OCR_PAGES] pages. */
    private fun ocrMissingPages(file: File, pages: MutableList<String>, maxChars: Int, maxPages: Int) {
        android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { pdf ->
                val count = minOf(pdf.pageCount, maxPages)
                // PdfBox failed or stopped early: list the pages still to read.
                if (pages.isEmpty()) repeat(minOf(count, MAX_OCR_PAGES)) { pages.add("") }
                val todo = pages.indices.filter { pages[it].length < MIN_PAGE_TEXT }.take(MAX_OCR_PAGES)
                if (todo.isEmpty()) return
                // Scanned pages need the text scanner; download it now if missing (shown in a notification).
                if (!OcrModel.ensureReady(context)) return
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                try {
                    var total = pages.sumOf { it.length }
                    for (i in todo) {
                        if (i >= count || total >= maxChars) break
                        pdf.openPage(i).use { page ->
                            // About 150 dpi: sharp enough for text recognition, small enough for memory.
                            val scale = 150f / 72f
                            val bitmap = Bitmap.createBitmap(
                                (page.width * scale).toInt(), (page.height * scale).toInt(), Bitmap.Config.ARGB_8888,
                            )
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val result = OcrModel.await { recognizer.process(InputImage.fromBitmap(bitmap, 0)) }
                            bitmap.recycle()
                            total += result.text.length - pages[i].length
                            pages[i] = result.text
                        }
                    }
                } finally {
                    recognizer.close()
                }
            }
        }
    }

    /**
     * Reads a File Upload document page by page, for books of any size: PDF pages (stored text with
     * PdfBox, scanned pages with ML Kit, up to [MAX_OCR_PAGES]), or parts of about 3,000 characters for
     * Word and text files (page 0 = no page numbers). [onTotal] gets the number of PDF pages to read.
     * Blocking: call on a background thread. Returns false when the file can't be read at all.
     */
    fun readPages(uri: Uri, maxPages: Int, onTotal: (Int) -> Unit, onPage: (page: Int, text: String) -> Unit): Boolean {
        var any = false
        val emit: (Int, String) -> Unit = { page, text -> any = true; onPage(page, clean(text)) }
        try {
            val name = nameOf(uri).lowercase()
            val type = context.contentResolver.getType(uri).orEmpty()
            when {
                type == "application/pdf" || name.endsWith(".pdf") -> readPdfPages(uri, maxPages, onTotal, emit)
                name.endsWith(".docx") || type.contains("wordprocessingml") -> readDocx(uri)?.let { parts(it, emit) }
                type.startsWith("text/") || TEXT_EXTENSIONS.any { name.endsWith(it) } -> readPlainParts(uri, maxPages, emit)
                else -> return false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Keep what was read before the error (e.g. a damaged last page).
        }
        return any
    }

    private fun clean(text: String) = text.replace(Regex("[ \\t]+"), " ").replace(Regex("\\n{3,}"), "\n\n").trim()

    private fun readPdfPages(uri: Uri, maxPages: Int, onTotal: (Int) -> Unit, emit: (Int, String) -> Unit) {
        val copy = File(context.cacheDir, "book.pdf")
        context.contentResolver.openInputStream(uri)?.use { input -> copy.outputStream().use { input.copyTo(it) } } ?: return
        var renderer: PdfRenderer? = null
        var fd: android.os.ParcelFileDescriptor? = null
        var recognizer: com.google.mlkit.vision.text.TextRecognizer? = null
        var ocrUsed = 0
        var ocrReady: Boolean? = null
        /** A scanned page (no stored text): read it with ML Kit while the budget lasts. */
        fun ocr(index: Int): String {
            if (ocrUsed >= MAX_OCR_PAGES) return ""
            // First scanned page: make sure the text scanner is installed (download shown in a notification).
            val canRead = ocrReady ?: OcrModel.ensureReady(context).also { ocrReady = it }
            if (!canRead) return ""
            ocrUsed++
            return runCatching {
                val r = renderer ?: run {
                    fd = android.os.ParcelFileDescriptor.open(copy, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
                    PdfRenderer(fd!!).also { renderer = it }
                }
                if (index >= r.pageCount) return ""
                val rec = recognizer ?: TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).also { recognizer = it }
                r.openPage(index).use { page ->
                    val scale = 150f / 72f
                    val bitmap = Bitmap.createBitmap((page.width * scale).toInt(), (page.height * scale).toInt(), Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val text = OcrModel.await { rec.process(InputImage.fromBitmap(bitmap, 0)) }.text
                    bitmap.recycle()
                    text
                }
            }.getOrDefault("")
        }
        try {
            val doc = runCatching {
                PDFBoxResourceLoader.init(context)
                PDDocument.load(copy, MemoryUsageSetting.setupTempFileOnly())
            }.getOrNull()
            if (doc == null) {
                // PdfBox can't open it: read the first pages as pictures.
                val r = runCatching { ocr(0); renderer }.getOrNull() ?: return
                val total = minOf(r.pageCount, maxPages, MAX_OCR_PAGES)
                onTotal(total)
                ocrUsed = 0
                for (i in 0 until total) emit(i + 1, ocr(i))
                return
            }
            doc.use {
                val total = minOf(doc.numberOfPages, maxPages)
                onTotal(total)
                val stripper = PDFTextStripper().apply { pageEnd = BookContext.PAGE_BREAK.toString() }
                var start = 1
                while (start <= total) {
                    val end = minOf(total, start + PDF_BATCH - 1)
                    stripper.startPage = start
                    stripper.endPage = end
                    val texts = runCatching { stripper.getText(doc).split(BookContext.PAGE_BREAK) }.getOrDefault(emptyList())
                    for (page in start..end) {
                        val stored = texts.getOrNull(page - start).orEmpty().trim()
                        emit(page, if (stored.length >= MIN_PAGE_TEXT) stored else ocr(page - 1).ifBlank { stored })
                    }
                    start = end + 1
                }
            }
        } finally {
            recognizer?.close()
            renderer?.close()
            fd?.close()
            copy.delete()
        }
    }

    /** Word files: parts of about [PART] characters, cut between paragraphs. */
    private fun parts(text: String, emit: (Int, String) -> Unit) {
        val buf = StringBuilder()
        for (para in text.split('\n')) {
            if (buf.length + para.length > PART && buf.isNotEmpty()) { emit(0, buf.toString()); buf.setLength(0) }
            buf.append(para).append('\n')
        }
        if (buf.isNotBlank()) emit(0, buf.toString())
    }

    /** Text files of any size, read in parts without loading the whole file. */
    private fun readPlainParts(uri: Uri, maxParts: Int, emit: (Int, String) -> Unit) {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
            val buf = StringBuilder()
            var count = 0
            while (count < maxParts) {
                val line = reader.readLine() ?: break
                buf.append(line).append('\n')
                if (buf.length >= PART) { emit(0, buf.toString()); buf.setLength(0); count++ }
            }
            if (buf.isNotBlank() && count < maxParts) emit(0, buf.toString())
        }
    }

    companion object {
        /** Tool forms put the text in their text box, so they keep it short. */
        const val MAX_CHARS = 40_000
        const val MAX_PDF_PAGES = 30

        /** File Upload reads PDFs in batches of this many pages. */
        private const val PDF_BATCH = 50
        /** Word and text files are cut into parts of about this many characters (no page numbers). */
        private const val PART = 3_000

        /** Scanned pages are slow to read (about a second each), so only this many are read. */
        private const val MAX_OCR_PAGES = 60
        /** A PDF page with less stored text than this is treated as a scan. */
        private const val MIN_PAGE_TEXT = 20

        private val TEXT_EXTENSIONS = listOf(
            ".txt", ".md", ".csv", ".json", ".xml", ".html", ".htm", ".kt", ".java", ".py", ".js", ".ts",
            ".c", ".cpp", ".h", ".cs", ".swift", ".go", ".rb", ".php", ".sql", ".rtf",
        )

        /** MIME types offered in the file picker. */
        val PICKER_TYPES = arrayOf(
            "application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "text/*",
            "application/json",
        )
    }
}
