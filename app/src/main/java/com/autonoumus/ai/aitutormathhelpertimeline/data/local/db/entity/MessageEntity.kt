package com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.entity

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
    /** Markdown with LaTeX for assistant messages. */
    val content: String,
    val createdAt: Long,
    /** 1 = liked, -1 = disliked, 0 = no feedback */
    val feedback: Int = 0,
    /** Photo the student sent with this message, kept on the phone (files/chat_images/...). */
    val imagePath: String? = null,
    /** Name of the document sent with this message (File Upload, tool forms). */
    val fileName: String? = null,
)
