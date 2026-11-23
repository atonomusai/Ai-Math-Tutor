package com.autonoumus.ai.aitutormathhelpertimeline.data.local.prefs

import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.UserPreferencesRepository
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Small settings stored on the phone with DataStore (backed up with the chat history). */
@Singleton
class AppPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : UserPreferencesRepository {
    override val onboardingDone: Flow<Boolean> = dataStore.data.map { it[ONBOARDING_DONE] ?: false }
    override val appLanguage: Flow<String?> = dataStore.data.map { it[APP_LANGUAGE] }
    override val defaultVoice: Flow<String?> = dataStore.data.map { it[DEFAULT_VOICE] }
    /** True once the "Meet your AI Tutor" tooltip on the Tools screen has been closed. */
    override val tutorTipDismissed: Flow<Boolean> = dataStore.data.map { it[TUTOR_TIP_DISMISSED] ?: false }
    /** True once the "Thanks for using" review sheet has been shown. */
    override val reviewAsked: Flow<Boolean> = dataStore.data.map { it[REVIEW_ASKED] ?: false }

    override suspend fun setOnboardingDone(done: Boolean) {
        dataStore.edit { it[ONBOARDING_DONE] = done }
    }
    override suspend fun setAppLanguage(code: String) {
        dataStore.edit { it[APP_LANGUAGE] = code }
    }
    override suspend fun setDefaultVoice(voice: String) {
        dataStore.edit { it[DEFAULT_VOICE] = voice }
    }
    override suspend fun setTutorTipDismissed() {
        dataStore.edit { it[TUTOR_TIP_DISMISSED] = true }
    }
    override suspend fun setReviewAsked() {
        dataStore.edit { it[REVIEW_ASKED] = true }
    }

    companion object {
        /** File: files/datastore/app_prefs.preferences_pb (included in backup rules). */
        const val FILE_NAME = "app_prefs"

        private val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        private val APP_LANGUAGE = stringPreferencesKey("app_language")
        private val DEFAULT_VOICE = stringPreferencesKey("default_voice")
        private val TUTOR_TIP_DISMISSED = booleanPreferencesKey("tutor_tip_dismissed")
        private val REVIEW_ASKED = booleanPreferencesKey("review_asked")
    }
}
