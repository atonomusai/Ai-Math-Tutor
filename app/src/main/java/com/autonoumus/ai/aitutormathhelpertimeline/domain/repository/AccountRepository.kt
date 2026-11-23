package com.autonoumus.ai.aitutormathhelpertimeline.domain.repository

/** The user's account on the backend (anonymous sign-in). */
interface AccountRepository {
    /** Whether the backend counts this user as PRO. Throws when the backend can't be reached. */
    suspend fun isPro(): Boolean
}
