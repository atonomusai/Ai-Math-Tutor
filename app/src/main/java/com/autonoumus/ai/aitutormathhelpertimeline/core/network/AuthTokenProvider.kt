package com.autonoumus.ai.aitutormathhelpertimeline.core.network

import android.content.Context
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gives the Firebase ID token of the silent (anonymous) sign-in, sent to the backend as
 * "Authorization: Bearer <token>". Called on OkHttp's background thread, so it may block.
 */
interface AuthTokenProvider {
    fun currentToken(): String?
}

/**
 * Signs in anonymously with Firebase the first time (no login screen) and returns the ID token.
 * Firebase refreshes the token itself before it expires (1 hour). Returns null while
 * app/google-services.json is missing, which only works with a local backend (AUTH_DISABLED=true).
 */
@Singleton
class FirebaseTokenProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : AuthTokenProvider {

    override fun currentToken(): String? {
        if (FirebaseApp.getApps(context).isEmpty()) return null
        return runCatching {
            val auth = FirebaseAuth.getInstance()
            val user = auth.currentUser
                ?: Tasks.await(auth.signInAnonymously(), TIMEOUT_S, TimeUnit.SECONDS).user
                ?: return null
            Tasks.await(user.getIdToken(false), TIMEOUT_S, TimeUnit.SECONDS).token
        }.onFailure { Log.w("Auth", "Firebase sign-in failed", it) }.getOrNull()
    }

    private companion object {
        const val TIMEOUT_S = 15L
    }
}
