package com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One chat (AI Tutor, a scan, or a tool result). Stored only on the phone. */
@Entity(
    tableName = "conversations",
    indices = [Index("updatedAt"), Index("isBookmarked")],
)
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val featureId: String,
    val subtaskId: String? = null,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isBookmarked: Boolean = false,
)
