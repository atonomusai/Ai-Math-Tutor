package com.autonoumus.ai.aitutormathhelpertimeline.domain.repository

import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.AnswerEvent
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.ChatQuestion
import kotlinx.coroutines.flow.Flow

/** Asks the AI. Cancelling the collector stops the request. */
interface ChatRepository {
    fun streamAnswer(question: ChatQuestion): Flow<AnswerEvent>
}
