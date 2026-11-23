package com.autonoumus.ai.aitutormathhelpertimeline.data.local.db

import com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.dao.ConversationPreview
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.entity.ConversationEntity
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.entity.MessageEntity
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.ChatMessage
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Conversation
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.ConversationSummary
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Role

// Room rows -> app models. Kept in the data layer so Room annotations never reach the UI.

fun ConversationEntity.toDomain() = Conversation(
    id = id,
    featureId = featureId,
    subtaskId = subtaskId,
    title = title,
    isBookmarked = isBookmarked,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun ConversationPreview.toDomain() = ConversationSummary(conversation.toDomain(), preview)

fun MessageEntity.toDomain() = ChatMessage(
    id = id,
    conversationId = conversationId,
    role = Role.fromWire(role),
    text = content,
    imagePath = imagePath,
    fileName = fileName,
    feedback = feedback,
)
