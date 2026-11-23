package com.autonoumus.ai.aitutormathhelpertimeline.domain.repository

import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.FeedbackMessage
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.SendResult

/** Feature requests and support messages (Settings). */
interface FeedbackRepository {
    suspend fun send(message: FeedbackMessage): SendResult
}
