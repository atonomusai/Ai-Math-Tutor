package com.autonoumus.ai.aitutormathhelpertimeline

import android.app.Application
import com.autonoumus.ai.aitutormathhelpertimeline.core.network.AuthTokenProvider
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlin.concurrent.thread

@HiltAndroidApp
class AiTutorApp : Application() {

    @Inject lateinit var tokens: AuthTokenProvider

    override fun onCreate() {
        super.onCreate()
        // Sign in silently in the background so the first question doesn't wait for it.
        thread(name = "auth-warmup", isDaemon = true) { runCatching { tokens.currentToken() } }
    }
}
