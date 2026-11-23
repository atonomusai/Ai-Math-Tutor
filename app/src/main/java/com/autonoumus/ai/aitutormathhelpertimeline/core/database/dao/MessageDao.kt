package com.autonoumus.ai.aitutormathhelpertimeline.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.autonoumus.ai.aitutormathhelpertimeline.core.database.entity.MessageEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC, id ASC")
    fun observeForConversation(conversationId: Long): Flow<List<MessageEntity>>

    /** Last messages sent with each request as chat memory. */
    @Query("SELECT * FROM (SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY id DESC LIMIT :limit) ORDER BY id ASC")
    suspend fun recent(conversationId: Long, limit: Int): List<MessageEntity>

    @Insert
    suspend fun insert(message: MessageEntity): Long

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun getById(id: Long): MessageEntity?

    @Query("UPDATE messages SET content = :content WHERE id = :id")
    suspend fun updateContent(id: Long, content: String)

    @Query("UPDATE messages SET feedback = :feedback WHERE id = :id")
    suspend fun setFeedback(id: Long, feedback: Int)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun delete(id: Long)
}
