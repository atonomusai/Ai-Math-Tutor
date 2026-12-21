package com.autonoumus.ai.aitutormathhelpertimeline.data.local.files

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.book.BookRef
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Where a conversation's files live on the phone (inside the app's private files folder):
 * - documents/<id>.txt and documents/<id>.name: the File Upload document and its name
 * - chat_images/<id>/: photos sent in that chat
 * Blocking file access: call from a background dispatcher.
 */
@Singleton
class ChatFiles @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val documents get() = File(context.filesDir, DOCUMENTS)
    private val images get() = File(context.filesDir, IMAGES)

    fun documentText(conversationId: Long) = File(documents, "$conversationId.txt")

    fun documentName(conversationId: Long) = File(documents, "$conversationId.name")

    /** Copies a photo next to the conversation and returns the copy's path. */
    fun keepPhoto(conversationId: Long, sourcePath: String): String? = runCatching {
        val dir = File(images, conversationId.toString()).apply { mkdirs() }
        val target = File(dir, "${System.currentTimeMillis()}.jpg")
        File(sourcePath).copyTo(target, overwrite = true)
        target.absolutePath
    }.getOrNull()

    fun deleteConversation(conversationId: Long) {
        // A File Upload book is kept in its own index file (BookLibrary); remove it with the chat.
        runCatching { documentText(conversationId).takeIf { it.exists() }?.readText() }.getOrNull()
            ?.let { BookRef.idOf(it) }
            ?.let { id -> File(File(documents, "books"), "$id.db").delete(); File(File(documents, "books"), "$id.db-journal").delete() }
        documentText(conversationId).delete()
        documentName(conversationId).delete()
        File(images, conversationId.toString()).deleteRecursively()
    }

    /** Every saved document and photo, plus the cache (picked photos, PDF copies). */
    fun deleteEverything() {
        listOf(DOCUMENTS, IMAGES, LEGACY_UPLOADS).forEach { File(context.filesDir, it).deleteRecursively() }
        context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    private companion object {
        const val DOCUMENTS = "documents"
        const val IMAGES = "chat_images"
        /** Used by older versions of the app. */
        const val LEGACY_UPLOADS = "uploads"
    }
}
