package com.autonoumus.ai.aitutormathhelpertimeline.data.remote

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * An id for this phone that stays the same when the app is deleted and installed again or its
 * data is cleared (a new install gets a new Firebase uid). The backend counts free questions per
 * phone as well as per uid, so reinstalling does not give new free questions.
 *
 * It is ANDROID_ID (unique per phone, user and app signing key; no permission needed) hashed with
 * SHA-256, so the real id never leaves the phone. Used only to stop abuse of the free limit,
 * never for ads (declare "Device or other IDs: fraud prevention" in Play's Data safety form).
 */
@Singleton
class DeviceIdProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    /** 64 hex characters. Worked out once, on the first network call (an OkHttp thread). */
    val id: String by lazy { sha256("ai-tutor:" + (androidId() ?: fallbackId())) }

    @SuppressLint("HardwareIds")
    private fun androidId(): String? =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            ?.takeIf { it.isNotBlank() && it != BROKEN_ANDROID_ID }

    /** Very rare phones without ANDROID_ID: a random id kept until the app's data is cleared. */
    private fun fallbackId(): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString(KEY, null) ?: UUID.randomUUID().toString().also { prefs.edit().putString(KEY, it).apply() }
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        /** Returned by a bug on some old Android 2.2 phones; not unique. */
        const val BROKEN_ANDROID_ID = "9774d56d682e549c"
        const val PREFS = "device"
        const val KEY = "fallback_id"
    }
}
