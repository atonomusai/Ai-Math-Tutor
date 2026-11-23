package com.autonoumus.ai.aitutormathhelpertimeline.data.repository

import androidx.room.withTransaction
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.AppDatabase
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.dao.ConversationDao
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.dao.MessageDao
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.entity.ConversationEntity
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.entity.MessageEntity
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.toDomain
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.ChatFiles
import com.autonoumus.ai.aitutormathhelpertimeline.di.IoDispatcher
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.AttachedDocument
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.ChatMessage
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Conversation
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.ConversationSummary
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Role
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.ConversationRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Chat history in Room plus each chat's photos and document in the app's files folder. */
@Singleton
class ConversationRepositoryImpl @Inject constructor(
    private val database: AppDatabase,
    private val conversations: ConversationDao,
    private val messages: MessageDao,
    private val files: ChatFiles,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ConversationRepository {

    override fun observeSummaries(bookmarkedOnly: Boolean): Flow<List<ConversationSummary>> =
        conversations.observePreviews(bookmarkedOnly).map { rows -> rows.map { it.toDomain() } }

    override suspend fun getConversation(id: Long): Conversation? = conversations.getById(id)?.toDomain()

    override suspend fun getMessages(conversationId: Long, limit: Int): List<ChatMessage> =
        messages.recent(conversationId, limit).map { it.toDomain() }

    override suspend fun createConversation(featureId: String, subtaskId: String?, title: String): Long {
        val now = System.currentTimeMillis()
        return conversations.insert(
            ConversationEntity(featureId = featureId, subtaskId = subtaskId, title = title, createdAt = now, updatedAt = now),
        )
    }

    override suspend fun addMessage(
        conversationId: Long,
        role: Role,
        text: String,
        photoPath: String?,
        fileName: String?,
    ): ChatMessage {
        val kept = photoPath?.let { withContext(io) { files.keepPhoto(conversationId, it) } }
        val now = System.currentTimeMillis()
        val entity = MessageEntity(
            conversationId = conversationId,
            role = role.wire,
            content = text,
            createdAt = now,
            imagePath = kept,
            fileName = fileName,
        )
        val id = database.withTransaction {
            val newId = messages.insert(entity)
            conversations.touch(conversationId, now)
            newId
        }
        return entity.copy(id = id).toDomain()
    }

    override suspend fun deleteMessage(messageId: Long) = messages.delete(messageId)

    override suspend fun setFeedback(messageId: Long, value: Int) = messages.setFeedback(messageId, value)

    override suspend fun setBookmarked(conversationId: Long, bookmarked: Boolean) =
        conversations.setBookmarked(conversationId, bookmarked)

    override suspend fun delete(conversationId: Long) {
        conversations.delete(conversationId) // messages go with it (foreign key cascade)
        withContext(io) { files.deleteConversation(conversationId) }
    }

    override suspend fun deleteEverything() {
        withContext(io) {
            database.clearAllTables()
            files.deleteEverything()
        }
    }

    override suspend fun saveDocument(conversationId: Long, document: AttachedDocument) {
        withContext(io) {
            runCatching {
                files.documentText(conversationId).apply { parentFile?.mkdirs() }.writeText(document.text)
                document.name?.let { files.documentName(conversationId).writeText(it) }
            }
        }
    }

    override suspend fun loadDocument(conversationId: Long): AttachedDocument? = withContext(io) {
        val text = files.documentText(conversationId).takeIf { it.exists() }?.readText() ?: return@withContext null
        val name = files.documentName(conversationId).takeIf { it.exists() }?.readText()
        AttachedDocument(text, name)
    }
}
