package com.autonoumus.ai.aitutormathhelpertimeline.core.network

import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/** Adds the sign-in token to every backend request. */
@Singleton
class AuthInterceptor @Inject constructor(
    private val tokens: AuthTokenProvider,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val token = runCatching { tokens.currentToken() }.getOrNull()
        val request = if (token.isNullOrBlank()) {
            chain.request()
        } else {
            chain.request().newBuilder().header("Authorization", "Bearer $token").build()
        }
        return chain.proceed(request)
    }
}
