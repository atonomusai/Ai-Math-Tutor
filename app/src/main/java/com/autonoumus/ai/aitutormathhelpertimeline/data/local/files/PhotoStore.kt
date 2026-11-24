package com.autonoumus.ai.aitutormathhelpertimeline.data.local.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import com.autonoumus.ai.aitutormathhelpertimeline.di.DefaultDispatcher
import com.autonoumus.ai.aitutormathhelpertimeline.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Photos taken or picked by the student. They are shrunk before upload (longest side 1600 px,
 * JPEG 80%, about 150–300 KB) and written to the cache folder. Every function is main-safe.
 */
@Singleton
class PhotoStore @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
    @DefaultDispatcher private val default: CoroutineDispatcher,
) {

    /** Copies a picked or captured photo (content:// or file://) into the cache, upright and shrunk. */
    suspend fun importPhoto(uri: Uri, maxSide: Int = MAX_SIDE): String? = withContext(io) {
        runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxSide || bounds.outHeight / (sample * 2) >= maxSide) sample *= 2
            val bitmap = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@runCatching null
            val rotation = resolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
            writeJpeg(bitmap, maxSide, rotation)
        }.getOrNull()
    }

    /** Saves a bitmap (shrunk, optionally turned by [rotation] degrees) and returns its path. */
    suspend fun saveBitmap(source: Bitmap, rotation: Float = 0f, maxSide: Int = MAX_SIDE): String =
        withContext(io) { writeJpeg(source, maxSide, rotation) }

    /**
     * Turns [source] by [rotation] degrees, keeps only [area] (in pixels of the turned photo;
     * null keeps everything) and saves the result. The UI measures the frame on the main thread
     * and passes plain numbers, so no view is touched here.
     */
    suspend fun saveCrop(source: Bitmap, area: Rect?, rotation: Int = 0): String {
        val cropped = withContext(default) {
            val turned = if (rotation % 360 != 0) turn(source, rotation.toFloat()) else source
            val box = area?.let { clamp(it, turned.width, turned.height) }
            if (box == null) turned else Bitmap.createBitmap(turned, box.left, box.top, box.width(), box.height())
        }
        return saveBitmap(cropped)
    }

    /** The photo turned by 90° (for the crop screens). */
    suspend fun turned(source: Bitmap): Bitmap = withContext(default) { turn(source, 90f) }

    /** Whether a saved photo is still on disk (old chats may point at deleted files). */
    suspend fun exists(path: String): Boolean = withContext(io) { File(path).exists() }

    /** Reads a saved photo back, e.g. to show it for cropping. */
    suspend fun load(path: String): Bitmap? = withContext(io) { BitmapFactory.decodeFile(path) }

    /** Turns a saved photo by 90° and returns the new file. */
    suspend fun rotate(path: String): String? = withContext(io) {
        BitmapFactory.decodeFile(path)?.let { writeJpeg(it, MAX_SIDE, 90f) }
    }

    /** Base64 of a saved photo, as the backend expects it. */
    suspend fun base64(path: String): String? = withContext(io) {
        runCatching { Base64.encodeToString(File(path).readBytes(), Base64.NO_WRAP) }.getOrNull()
    }

    private fun turn(source: Bitmap, degrees: Float): Bitmap =
        Bitmap.createBitmap(source, 0, 0, source.width, source.height, Matrix().apply { postRotate(degrees) }, true)

    private fun clamp(area: Rect, width: Int, height: Int): Rect {
        val left = area.left.coerceIn(0, width - 1)
        val top = area.top.coerceIn(0, height - 1)
        return Rect(left, top, area.right.coerceIn(left + 1, width), area.bottom.coerceIn(top + 1, height))
    }

    private fun writeJpeg(source: Bitmap, maxSide: Int, rotation: Float): String {
        val scale = minOf(1f, maxSide.toFloat() / maxOf(source.width, source.height))
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postRotate(rotation)
        }
        val bitmap = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        val file = File(context.cacheDir, "photo_${System.nanoTime()}.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        return file.absolutePath
    }

    private companion object {
        const val MAX_SIDE = 1600
        const val JPEG_QUALITY = 80
    }
}
