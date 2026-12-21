package com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.book

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import android.net.Uri
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.DocumentReader
import com.autonoumus.ai.aitutormathhelpertimeline.di.ApplicationScope
import com.autonoumus.ai.aitutormathhelpertimeline.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** The document being read for File Upload. */
data class BookImport(
    val name: String? = null,
    val reading: Boolean = false,
    val pagesRead: Int = 0,
    /** Total pages of a PDF, 0 when unknown (Word, text). */
    val totalPages: Int = 0,
    /** What the chat gets: the whole text of a small document, or a [BookRef] to a book on the phone. */
    val result: String? = null,
    val unreadable: Boolean = false,
    /** Not enough free storage on the phone for the book's index. */
    val noSpace: Boolean = false,
)

/** Thrown inside page reading to stop early; DocumentReader.readPages keeps the pages read so far. */
class StopReading : Exception()

/** Points a chat to a book stored on the phone, in place of the book's text. */
object BookRef {
    private const val PREFIX = "\u0001book:"
    fun of(id: String) = PREFIX + id
    fun idOf(text: String?): String? = text?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.takeIf { ID.matches(it) }
    private val ID = Regex("[0-9a-f-]{36}")
}

/**
 * Reads File Upload documents of any size, page by page, into a search index on the phone
 * ([SqliteChunkStore], one file per book in files/documents/books). Small documents (about 12 pages)
 * stay plain text and are sent whole. Reading runs in the app's scope, so it keeps going when the
 * sheet is closed; [state] shows the progress. Big books also start [BookReadingService], so reading
 * keeps going (with a progress notification) when the student leaves the app.
 */
@Singleton
class BookLibrary @Inject constructor(
    @ApplicationContext private val context: Context,
    private val reader: DocumentReader,
    @ApplicationScope private val appScope: CoroutineScope,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val _state = MutableStateFlow(BookImport())
    val state: StateFlow<BookImport> = _state.asStateFlow()
    private var job: Job? = null

    private val dir get() = File(File(context.filesDir, "documents"), "books")
    fun fileOf(id: String) = File(dir, "$id.db")

    fun start(uri: Uri) {
        job?.cancel()
        _state.value = BookImport(reading = true)
        job = appScope.launch(io) {
            var store: SqliteChunkStore? = null
            var id: String? = null
            try {
                val name = reader.displayName(uri)
                _state.update { it.copy(name = name) }
                val small = StringBuilder()
                var builder: BookBuilder? = null
                var pages = 0
                var noSpace = false
                val ok = reader.readPages(
                    uri,
                    maxPages = BookLimits.MAX_PAGES,
                    onTotal = { total -> _state.update { it.copy(totalPages = total) } },
                ) { page, text ->
                    ensureActive()
                    pages++
                    val b = builder
                    if (b != null) {
                        b.addPage(page, text)
                    } else {
                        if (small.isNotEmpty()) small.append(BookContext.PAGE_BREAK)
                        small.append(text)
                        if (small.length > BookLimits.SMALL_DOC) {
                            // Too big to send whole: move what was read into a book file and keep going there.
                            val total = _state.value.totalPages
                            val needed = maxOf(BookLimits.MIN_FREE_BYTES, total * BookLimits.BYTES_PER_PAGE)
                            // (readPages keeps going after errors, so stop it and report afterwards)
                            if (context.filesDir.usableSpace < needed) { noSpace = true; throw StopReading() }
                            id = UUID.randomUUID().toString()
                            val s = SqliteChunkStore.create(fileOf(id!!)).also { store = it }
                            val nb = BookBuilder(s).also { builder = it }
                            s.putMeta(BookBuilder.META_NAME, name)
                            startService()
                            val read = small.split(BookContext.PAGE_BREAK)
                            read.forEachIndexed { i, p -> nb.addPage(if (page > 0) page - read.size + 1 + i else 0, p) }
                            small.setLength(0)
                        }
                    }
                    if (pages % 10 == 0) _state.update { it.copy(pagesRead = pages) }
                    // Storage almost full while reading: stop here and keep the pages read so far.
                    if (builder != null && pages % 500 == 0 && context.filesDir.usableSpace < LOW_SPACE_BYTES) throw StopReading()
                }
                if (noSpace) throw NoSpace()
                val result = when {
                    !ok -> null
                    builder != null -> { builder!!.finish(); BookRef.of(id!!) }
                    small.any { !it.isWhitespace() } -> small.toString().replace(BookContext.PAGE_BREAK, '\n').trim()
                    else -> null
                }
                store?.close(); store = null
                if (result == null) id?.let { fileOf(it).delete() }
                _state.value = if (result == null) BookImport(unreadable = true)
                else BookImport(name = name, pagesRead = pages, totalPages = _state.value.totalPages, result = result)
            } catch (e: CancellationException) {
                store?.close()
                id?.let { fileOf(it).delete() }
                throw e
            } catch (e: NoSpace) {
                store?.close()
                id?.let { fileOf(it).delete() }
                _state.value = BookImport(noSpace = true)
            } catch (e: Exception) {
                store?.close()
                id?.let { fileOf(it).delete() }
                _state.value = BookImport(unreadable = true)
            }
        }
    }

    private fun startService() {
        // Allowed while the app is on screen (the student just picked the file); if not, reading
        // still continues as long as the app is alive.
        runCatching { ContextCompat.startForegroundService(context, Intent(context, BookReadingService::class.java)) }
    }

    private class NoSpace : Exception()

    /** Stops reading and forgets the document (the remove button on the sheet). */
    fun clear() {
        job?.cancel()
        job = null
        _state.value = BookImport()
    }

    /** Hands the finished document to a chat; the sheet starts empty next time. */
    fun take(): BookImport = _state.value.also { if (!it.reading) _state.value = BookImport() }

    fun open(id: String): SqliteChunkStore? = SqliteChunkStore.open(fileOf(id))

    private companion object {
        const val LOW_SPACE_BYTES = 50L * 1024 * 1024
    }

    fun delete(id: String) {
        fileOf(id).delete()
        File(fileOf(id).path + "-journal").delete()
    }
}
