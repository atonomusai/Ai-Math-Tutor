package com.autonoumus.ai.aitutormathhelpertimeline.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversationId")],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    /** "user" or "assistant" */
    val role: String,
    /** Markdown with LaTeX for assistant messages. Images are never stored. */
    val content: String,
    val createdAt: Long,
    /** 1 = liked, -1 = disliked, 0 = no feedback */
    val feedback: Int = 0,
)
