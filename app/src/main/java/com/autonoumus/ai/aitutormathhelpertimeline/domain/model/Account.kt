package com.autonoumus.ai.aitutormathhelpertimeline.domain.model

/** Today's questions for this user and phone (GET /v1/config). */
data class DailyUsage(
    val pro: Boolean,
    val limit: Int,
    val used: Int,
    /** When the free questions come back (ISO time, start of the next UTC day). */
    val resetAt: String,
) {
    /** A free user who already used today's questions, also after reinstalling the app. */
    val limitReached: Boolean get() = !pro && limit > 0 && used >= limit
}

/** The photo or text was refused because it is adult content. */
class AdultContentException : Exception("adult content")
