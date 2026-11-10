package com.autonoumus.ai.aitutormathhelpertimeline.core.network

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
 * Used until Firebase is added (google-services.json). Sends no token, which works with the
 * backend running locally with AUTH_DISABLED=true. Replaced by FirebaseTokenProvider:
 *   FirebaseAuth.getInstance().currentUser ?: Tasks.await(signInAnonymously())
 *   then Tasks.await(user.getIdToken(false)).token
 */
@Singleton
class NoAuthTokenProvider @Inject constructor() : AuthTokenProvider {
    override fun currentToken(): String? = null
}
