package com.autonoumus.ai.aitutormathhelpertimeline.data.local.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.text.HtmlCompat
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.autonoumus.ai.aitutormathhelpertimeline.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads the text of a document the student picked (File Upload). Runs on the phone:
 * - plain text, CSV, Markdown, code: read directly
 * - Word (.docx): text taken from the file's XML
 * - PDF: each page is drawn and read with ML Kit text recognition (works for scans too)
 * Main-safe: the work runs on the IO dispatcher. [read] returns null when nothing readable was found.
 */
@Singleton
class DocumentReader @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {

    /** The file's name as the picker shows it. */
    suspend fun displayName(uri: Uri): String = withContext(io) { nameOf(uri) }

    /** The document's text (at most [MAX_CHARS]), or null when it can't be read. */
    suspend fun read(uri: Uri): String? = withContext(io) { readNow(uri) }

    private fun nameOf(uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment ?: "document"

    private fun readNow(uri: Uri): String? = runCatching {
        val name = nameOf(uri).lowercase()
        val type = context.contentResolver.getType(uri).orEmpty()
        val text = when {
            type == "application/pdf" || name.endsWith(".pdf") -> readPdf(uri)
            name.endsWith(".docx") || type.contains("wordprocessingml") -> readDocx(uri)
            type.startsWith("text/") || TEXT_EXTENSIONS.any { name.endsWith(it) } -> readPlain(uri)
            else -> null
        }
        text?.replace(Regex("[ \\t]+"), " ")?.replace(Regex("\\n{3,}"), "\n\n")?.trim()
            ?.take(MAX_CHARS)?.ifBlank { null }
    }.getOrNull()

    private fun readPlain(uri: Uri): String? =
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
            val buffer = CharArray(MAX_CHARS)
            val count = reader.read(buffer)
            if (count > 0) String(buffer, 0, count) else null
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

    private fun readPdf(uri: Uri): String? {
        // PdfRenderer needs a seekable file, so copy the document to the cache first.
        val copy = File(context.cacheDir, "upload.pdf")
        context.contentResolver.openInputStream(uri)?.use { input -> copy.outputStream().use { input.copyTo(it) } }
            ?: return null
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val out = StringBuilder()
        try {
            android.os.ParcelFileDescriptor.open(copy, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { pdf ->
                    for (i in 0 until minOf(pdf.pageCount, MAX_PDF_PAGES)) {
                        pdf.openPage(i).use { page ->
                            // About 150 dpi: sharp enough for text recognition, small enough for memory.
                            val scale = 150f / 72f
                            val bitmap = Bitmap.createBitmap(
                                (page.width * scale).toInt(), (page.height * scale).toInt(), Bitmap.Config.ARGB_8888,
                            )
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val result = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)))
                            bitmap.recycle()
                            out.append(result.text).append("\n\n")
                        }
                        if (out.length >= MAX_CHARS) break
                    }
                }
            }
        } finally {
            recognizer.close()
            copy.delete()
        }
        return out.toString()
    }

    companion object {
        /** The backend accepts about 60,000 characters per request; leave room for the chat. */
        const val MAX_CHARS = 40_000
        private const val MAX_PDF_PAGES = 30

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
