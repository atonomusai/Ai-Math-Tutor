package com.autonoumus.ai.aitutormathhelpertimeline.domain.repository

import kotlinx.coroutines.flow.Flow

/** Small settings and one-time flags kept on the phone. */
interface UserPreferencesRepository {
    val onboardingDone: Flow<Boolean>
    val appLanguage: Flow<String?>
    val defaultVoice: Flow<String?>
    /** True once the "Meet your AI Tutor" tooltip on the Tools screen has been closed. */
    val tutorTipDismissed: Flow<Boolean>
    /** True once the "Thanks for using" review sheet has been shown. */
    val reviewAsked: Flow<Boolean>
    /** Runtime permissions the system dialog has been shown for at least once (to spot "denied for good"). */
    val askedPermissions: Flow<Set<String>>

    suspend fun setOnboardingDone(done: Boolean)
    suspend fun setAppLanguage(code: String)
    suspend fun setDefaultVoice(voice: String)
    suspend fun setTutorTipDismissed()
    suspend fun setReviewAsked()
    suspend fun markPermissionAsked(permission: String)
}
