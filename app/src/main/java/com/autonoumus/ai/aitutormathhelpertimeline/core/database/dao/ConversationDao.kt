package com.autonoumus.ai.aitutormathhelpertimeline.core.database.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.autonoumus.ai.aitutormathhelpertimeline.core.database.entity.ConversationEntity
import kotlinx.coroutines.flow.Flow

/** A conversation with the start of its latest answer, for History and Bookmarks. */
data class ConversationPreview(
    @Embedded val conversation: ConversationEntity,
    val preview: String?,
)

@Dao
interface ConversationDao {
    @Query(
        """SELECT c.*, (SELECT m.content FROM messages m WHERE m.conversationId = c.id
           ORDER BY (m.role = 'assistant') DESC, m.createdAt DESC LIMIT 1) AS preview
           FROM conversations c WHERE (:bookmarkedOnly = 0 OR c.isBookmarked = 1)
           ORDER BY c.updatedAt DESC""",
    )
    fun observePreviews(bookmarkedOnly: Boolean): Flow<List<ConversationPreview>>

    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE isBookmarked = 1 ORDER BY updatedAt DESC")
    fun observeBookmarked(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE title LIKE '%' || :query || '%' ORDER BY updatedAt DESC")
    fun search(query: String): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun getById(id: Long): ConversationEntity?

    @Insert
    suspend fun insert(conversation: ConversationEntity): Long

    @Update
    suspend fun update(conversation: ConversationEntity)

    @Query("UPDATE conversations SET isBookmarked = :bookmarked WHERE id = :id")
    suspend fun setBookmarked(id: Long, bookmarked: Boolean)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM conversations")
    suspend fun deleteAll()
}
