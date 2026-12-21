package com.autonoumus.ai.aitutormathhelpertimeline.domain.repository

/**
 * Chooses which part of an attached document goes to the AI with a question, so a whole book costs
 * about the same per question as a few pages. Works on the phone, without extra AI calls.
 */
interface DocumentContextRepository {
    /**
     * Small documents: the whole text. Big ones: a digest of the whole document when the question asks
     * for a summary (or the file was just shared without a question), otherwise the passages that best
     * match [question], with page numbers.
     */
    suspend fun contextFor(documentText: String, question: String, firstQuestion: Boolean): String
}
