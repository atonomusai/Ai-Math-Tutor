package com.autonoumus.ai.aitutormathhelpertimeline.data.remote

import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/** Adds the sign-in token and this phone's id (see [DeviceIdProvider]) to every backend request. */
@Singleton
class AuthInterceptor @Inject constructor(
    private val tokens: AuthTokenProvider,
    private val device: DeviceIdProvider,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val token = runCatching { tokens.currentToken() }.getOrNull()
        val builder = chain.request().newBuilder().header("X-Device-Id", device.id)
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        return chain.proceed(builder.build())
    }
}
