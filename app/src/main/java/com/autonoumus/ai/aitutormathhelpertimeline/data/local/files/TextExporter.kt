package com.autonoumus.ai.aitutormathhelpertimeline.data.local.files

import android.content.Context
import android.net.Uri
import com.autonoumus.ai.aitutormathhelpertimeline.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Writes an answer to a file the student picked ("Export message"). Main-safe. */
@Singleton
class TextExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    suspend fun write(uri: Uri, text: String): Boolean = withContext(io) {
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } != null
        }.getOrDefault(false)
    }
}
