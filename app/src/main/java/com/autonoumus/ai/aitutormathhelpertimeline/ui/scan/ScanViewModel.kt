package com.autonoumus.ai.aitutormathhelpertimeline.ui.scan

import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.PhotoStore
import com.autonoumus.ai.aitutormathhelpertimeline.di.DefaultDispatcher
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.TextRecognitionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.max

/**
 * Where the yellow frame sits over the camera preview, measured on the main thread so the
 * photo can be cut later without touching any view. The preview uses fill-center scaling.
 */
data class FrameGeometry(
    val viewWidth: Int,
    val viewHeight: Int,
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    /** The frame in pixels of a photo [photoWidth] × [photoHeight] (already upright). */
    fun areaIn(photoWidth: Int, photoHeight: Int): Rect? {
        if (viewWidth <= 0 || viewHeight <= 0 || width <= 0f) return null
        val scale = max(viewWidth / photoWidth.toFloat(), viewHeight / photoHeight.toFloat())
        val offsetX = (photoWidth * scale - viewWidth) / 2f
        val offsetY = (photoHeight * scale - viewHeight) / 2f
        val l = ((left + offsetX) / scale).toInt()
        val t = ((top + offsetY) / scale).toInt()
        return Rect(l, t, l + (width / scale).toInt(), t + (height / scale).toInt())
    }
}

sealed interface ScanEvent {
    /** "Check the text": show [photo] (saved at [path]) with Retake, confirm and Rotate. */
    data class Review(val path: String, val photo: Bitmap) : ScanEvent
    /** "Unable to detect the content". */
    data object Failed : ScanEvent
    /** Nothing to read on the photo (an empty page). */
    data object NoText : ScanEvent
    /** The photo is too blurry to read. */
    data object Blurry : ScanEvent
    /** Math mode, but the photo has words and no math: suggest General mode. [path] is the cut photo. */
    data class NoMath(val path: String) : ScanEvent
    /** Readable: open the chat with this photo. */
    data class Open(val path: String) : ScanEvent
}

/** Scan & Solve: photo import, capture, crop, rotate and the on-phone text check, off the main thread. */
@HiltViewModel
class ScanViewModel @Inject constructor(
    private val photos: PhotoStore,
    private val recognition: TextRecognitionRepository,
    @DefaultDispatcher private val default: CoroutineDispatcher,
) : ViewModel() {

    private val _capturing = MutableStateFlow(false)
    val capturing: StateFlow<Boolean> = _capturing.asStateFlow()

    private val _events = Channel<ScanEvent>(Channel.BUFFERED)
    val events: Flow<ScanEvent> = _events.receiveAsFlow()

    private var scanJob: Job? = null

    fun picked(uri: Uri) {
        viewModelScope.launch { photos.importPhoto(uri)?.let { review(it) } }
    }

    fun startCapture() {
        _capturing.value = true
    }

    fun captureFailed() {
        _capturing.value = false
    }

    /** A camera photo: turned upright and cut to the frame, then shown for checking. */
    fun captured(image: ImageProxy, frame: FrameGeometry) {
        viewModelScope.launch {
            try {
                val rotation = image.imageInfo.rotationDegrees
                val bitmap = try {
                    withContext(default) { image.toBitmap() }
                } finally {
                    image.close()
                }
                val upright = if (rotation % 180 == 0) bitmap.width to bitmap.height else bitmap.height to bitmap.width
                review(photos.saveCrop(bitmap, frame.areaIn(upright.first, upright.second), rotation))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "could not save the camera photo", e)
            } finally {
                _capturing.value = false
            }
        }
    }

    fun rotate(path: String) {
        viewModelScope.launch { photos.rotate(path)?.let { review(it) } }
    }

    /**
     * "Scanning...": cuts the photo to [area] and checks there is readable text before asking
     * the AI. The phone reads Latin script only, so "no text" is trusted only when
     * [trustEmpty] (General questions); Translate and Maths always go to the AI, which reads
     * any script and says when a photo is unreadable.
     */
    fun scan(path: String, area: Rect?, trustEmpty: Boolean, math: Boolean = false) {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val started = SystemClock.elapsedRealtime()
            val photo = photos.load(path)
            val cropped = if (photo != null && area != null) photos.saveCrop(photo, area) else path
            val text = recognition.readOnPhone(cropped)
            // No text found on the phone: is the photo empty or blurry? (A sharp photo in a script
            // the phone can't read still goes to the AI.)
            val quality = if (text.isNullOrBlank()) {
                photos.load(cropped)?.let { bmp -> withContext(default) { runCatching { ImageQuality.of(bmp) }.getOrNull() } }
            } else null
            // Let the scanning animation play at least once.
            delay((MIN_SCAN_MS - (SystemClock.elapsedRealtime() - started)).coerceAtLeast(0))
            val event = when {
                quality?.blank == true -> ScanEvent.NoText
                quality?.blurry == true -> ScanEvent.Blurry
                trustEmpty && text != null && text.isBlank() -> ScanEvent.Failed
                math && text != null && looksLikeNoMath(text) -> ScanEvent.NoMath(cropped)
                else -> ScanEvent.Open(cropped)
            }
            _events.send(event)
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        scanJob = null
    }

    private suspend fun review(path: String) {
        val bitmap = photos.load(path) ?: return
        _events.send(ScanEvent.Review(path, bitmap))
    }

    private companion object {
        const val TAG = "Scan"
        const val MIN_SCAN_MS = 1200L
        private val MATH_SIGNS = Regex("""[0-9=+×÷√π∑∫^²³<>≤≥%]|\\frac""")
        private val SPACES = Regex("""\s+""")

        /** Plenty of words and not a single digit or math sign: notes, not a math problem. */
        fun looksLikeNoMath(text: String): Boolean {
            val words = text.split(SPACES).count { w -> w.count { it.isLetter() } >= 3 }
            return words >= 12 && !MATH_SIGNS.containsMatchIn(text)
        }
    }
}
