package com.autonoumus.ai.aitutormathhelpertimeline.domain.repository

import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.AttachedDocument
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.ChatMessage
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Conversation
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.ConversationSummary
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Role
import kotlinx.coroutines.flow.Flow

/**
 * Chat history saved on the phone: conversations, their messages, and the photos and documents
 * that belong to them. Every function is main-safe.
 */
interface ConversationRepository {
    fun observeSummaries(bookmarkedOnly: Boolean): Flow<List<ConversationSummary>>

    suspend fun getConversation(id: Long): Conversation?

    /** Messages of a conversation, oldest first (at most [limit]). */
    suspend fun getMessages(conversationId: Long, limit: Int = 500): List<ChatMessage>

    /** Creates a conversation and returns its id. */
    suspend fun createConversation(featureId: String, subtaskId: String?, title: String): Long

    /**
     * Adds a message and marks the conversation as just used. A photo at [photoPath] is copied
     * next to the conversation so it is still there when the chat is opened from History.
     */
    suspend fun addMessage(
        conversationId: Long,
        role: Role,
        text: String,
        photoPath: String? = null,
        fileName: String? = null,
    ): ChatMessage

    suspend fun deleteMessage(messageId: Long)

    suspend fun setFeedback(messageId: Long, value: Int)

    suspend fun setBookmarked(conversationId: Long, bookmarked: Boolean)

    /** Deletes a conversation with its messages, photos and document. */
    suspend fun delete(conversationId: Long)

    /** "Delete Your Data": every conversation, photo, document and cached file. */
    suspend fun deleteEverything()

    suspend fun saveDocument(conversationId: Long, document: AttachedDocument)

    suspend fun loadDocument(conversationId: Long): AttachedDocument?
}
