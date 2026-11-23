package com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.entity.MessageEntity

@Dao
interface MessageDao {
    /** The last [limit] messages of a conversation, oldest first. */
    @Query("SELECT * FROM (SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY id DESC LIMIT :limit) ORDER BY id ASC")
    suspend fun recent(conversationId: Long, limit: Int): List<MessageEntity>

    @Insert
    suspend fun insert(message: MessageEntity): Long

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun getById(id: Long): MessageEntity?

    @Query("UPDATE messages SET feedback = :feedback WHERE id = :id")
    suspend fun setFeedback(id: Long, feedback: Int)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun delete(id: Long)
}
