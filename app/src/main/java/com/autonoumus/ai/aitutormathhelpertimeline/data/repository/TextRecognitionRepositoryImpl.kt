package com.autonoumus.ai.aitutormathhelpertimeline.data.repository

import android.graphics.BitmapFactory
import android.util.Log
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.PhotoStore
import com.autonoumus.ai.aitutormathhelpertimeline.data.remote.BackendApi
import com.autonoumus.ai.aitutormathhelpertimeline.data.remote.ImageDto
import com.autonoumus.ai.aitutormathhelpertimeline.data.remote.OcrRequest
import com.autonoumus.ai.aitutormathhelpertimeline.di.DefaultDispatcher
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.TextRecognitionRepository
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.OcrModel
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.AdultContentException
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ML Kit on the phone (Latin script), and the backend's Gemini OCR for everything else
 * (Urdu, Arabic, Chinese, handwriting...).
 */
@Singleton
class TextRecognitionRepositoryImpl @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val api: BackendApi,
    private val photos: PhotoStore,
    @DefaultDispatcher private val default: CoroutineDispatcher,
) : TextRecognitionRepository {

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    override suspend fun readOnPhone(photoPath: String): String? = withContext(default) {
        runCatching {
            // Text scanner still downloading: don't make the student wait, read on the server instead.
            if (!OcrModel.isReady(context)) {
                OcrModel.prepare(context)
                return@runCatching null
            }
            val bitmap = BitmapFactory.decodeFile(photoPath) ?: return@runCatching null
            OcrModel.await { recognizer.process(InputImage.fromBitmap(bitmap, 0)) }.text.trim()
        }.onFailure { Log.w(TAG, "on-phone recognition failed", it) }.getOrNull()
    }

    override suspend fun readAnywhere(photoPath: String): String {
        val onPhone = readOnPhone(photoPath).orEmpty()
        if (onPhone.length >= MIN_PHONE_TEXT) return onPhone
        return readOnServer(photoPath)?.takeIf { it.isNotBlank() } ?: onPhone
    }

    private suspend fun readOnServer(photoPath: String): String? {
        val data = photos.base64(photoPath) ?: return null
        return try {
            api.ocr(OcrRequest(ImageDto(JPEG, data))).text.trim()
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            if (e.code() == 422) throw AdultContentException()
            Log.w(TAG, "server recognition failed", e)
            null
        } catch (e: Exception) {
            Log.w(TAG, "server recognition failed", e)
            null
        }
    }

    private companion object {
        const val TAG = "TextRecognition"
        const val JPEG = "image/jpeg"
        /** Fewer characters than this from the phone means "try the server". */
        const val MIN_PHONE_TEXT = 3
    }
}
