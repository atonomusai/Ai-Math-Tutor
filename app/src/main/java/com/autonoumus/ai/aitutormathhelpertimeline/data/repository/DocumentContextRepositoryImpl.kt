package com.autonoumus.ai.aitutormathhelpertimeline.data.repository

import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.book.BookContext
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.book.BookEngine
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.book.BookLibrary
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.book.BookRef
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.book.SqliteChunkStore
import com.autonoumus.ai.aitutormathhelpertimeline.data.remote.BackendApi
import com.autonoumus.ai.aitutormathhelpertimeline.data.remote.KeywordsRequest
import com.autonoumus.ai.aitutormathhelpertimeline.di.IoDispatcher
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.DocumentContextRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Chooses what of a document goes to the AI, the way the big AI apps do it:
 *  - small documents: the whole text;
 *  - "summarize": the digest made when the book was read;
 *  - a question: keyword search on the phone, whole matching pages sent;
 *  - when the student's words are not the book's words (weak match), one short call asks the AI
 *    for the words the book would use (query rewriting) and the search runs again with them.
 * Books read by [BookLibrary] are searched in their index file; the last book stays open.
 */
@Singleton
class DocumentContextRepositoryImpl @Inject constructor(
    private val library: BookLibrary,
    private val api: BackendApi,
    @IoDispatcher private val io: CoroutineDispatcher,
) : DocumentContextRepository {

    private val lock = Mutex()
    private var openId: String? = null
    private var openStore: SqliteChunkStore? = null
    private var cachedText: String? = null
    private var cachedContext: BookContext? = null

    override suspend fun contextFor(documentText: String, question: String, firstQuestion: Boolean): String =
        withContext(io) {
            val engine: BookEngine = lock.withLock {
                val id = BookRef.idOf(documentText)
                if (id != null) {
                    val store = openStore?.takeIf { openId == id } ?: library.open(id)?.also {
                        openStore?.close()
                        openStore = it
                        openId = id
                    }
                    // The book's file is gone (data deleted): the AI is told, instead of failing.
                    store?.let { BookEngine(it) } ?: return@withContext MISSING_BOOK
                } else {
                    val book = cachedContext?.takeIf { cachedText == documentText }
                        ?: BookContext(documentText).also { cachedContext = it; cachedText = documentText }
                    // Small documents are sent whole.
                    book.engineOrNull ?: return@withContext book.forQuestion(question)
                }
            }
            if (engine.isSummary(question)) return@withContext lock.withLock { engine.summary() }
            val first = lock.withLock { engine.find(question) }
            if (first.strong) return@withContext first.text ?: lock.withLock { engine.forQuestion(question) }

            val outline = lock.withLock { engine.outline() }
            val keywords = rewrite(question, outline)
            lock.withLock {
                if (keywords.isNotEmpty()) engine.find(question, keywords).text?.let { return@withLock it }
                first.text ?: engine.forQuestion(question)
            }
        }

    /** Words the book would use for [question]; empty when offline or slow (the first search is used). */
    private suspend fun rewrite(question: String, outline: String): List<String> = try {
        withTimeoutOrNull(REWRITE_TIMEOUT_MS) { api.keywords(KeywordsRequest(question.take(500), outline)).keywords }.orEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }

    private companion object {
        const val MISSING_BOOK = "The document for this chat is no longer on the phone. Ask the student to upload it again."
        const val REWRITE_TIMEOUT_MS = 6_000L
    }
}
