package com.autonoumus.ai.aitutormathhelpertimeline.core.network

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hands large inputs (text taken from a PDF, form options) from a tool screen to the chat
 * screen, since navigation arguments must stay small. Read once with [take].
 */
@Singleton
class PendingInput @Inject constructor() {
    private var fileText: String? = null
    private var options: Map<String, String>? = null

    fun put(fileText: String? = null, options: Map<String, String>? = null) {
        this.fileText = fileText
        this.options = options
    }

    fun take(): Pair<String?, Map<String, String>?> {
        val result = fileText to options
        fileText = null
        options = null
        return result
    }
}
