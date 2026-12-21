package com.autonoumus.ai.aitutormathhelpertimeline.ui.scan

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.autonoumus.ai.aitutormathhelpertimeline.R
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Shows the photo with a yellow crop frame the student can drag: corners and edges resize it,
 * dragging inside moves it. Outside the frame is dimmed. [cropArea] gives only the part
 * inside the frame, so the AI sees just the question.
 */
class CropImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private var bitmap: Bitmap? = null
    private val imageRect = RectF()
    private val crop = RectF()
    private val density = resources.displayMetrics.density
    private val touchSlop = 28 * density
    /** Smallest frame; never larger than half the photo so thin photos still work. */
    private val minSize get() = min(64 * density, min(imageRect.width(), imageRect.height()) / 2f)

    /** True while the photo is being scanned: the frame cannot be moved. */
    var locked = false
    private val radius = 12 * density

    private val dim = Paint().apply { color = Color.argb(150, 0, 0, 0) }
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
        color = ContextCompat.getColor(context, R.color.text_selected)
    }
    private val handle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6 * density
        strokeCap = Paint.Cap.ROUND
        color = ContextCompat.getColor(context, R.color.text_selected)
    }
    private val dimPath = Path()

    private enum class Drag { NONE, MOVE, LEFT, TOP, RIGHT, BOTTOM, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }
    private var drag = Drag.NONE
    private var lastX = 0f
    private var lastY = 0f

    fun setBitmap(value: Bitmap?) {
        bitmap = value
        locked = false
        layoutImage(resetCrop = true)
        invalidate()
    }

    /**
     * The part of the photo inside the frame, in the photo's own pixels (null = the whole photo).
     * Only arithmetic: the photo itself is cut off the main thread by PhotoStore.saveCrop.
     */
    fun cropArea(): Rect? {
        val source = bitmap ?: return null
        if (imageRect.width() <= 0f) return null
        val scale = source.width / imageRect.width()
        val left = ((crop.left - imageRect.left) * scale).roundToInt().coerceIn(0, source.width - 1)
        val top = ((crop.top - imageRect.top) * scale).roundToInt().coerceIn(0, source.height - 1)
        val width = (crop.width() * scale).roundToInt().coerceIn(1, source.width - left)
        val height = (crop.height() * scale).roundToInt().coerceIn(1, source.height - top)
        return Rect(left, top, left + width, top + height)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutImage(resetCrop = true)
    }

    /** Fits the photo inside the view (like fitCenter); the frame starts around the whole photo. */
    private fun layoutImage(resetCrop: Boolean) {
        val bmp = bitmap ?: return
        if (width == 0 || height == 0) return
        val scale = min(width / bmp.width.toFloat(), height / bmp.height.toFloat())
        val w = bmp.width * scale
        val h = bmp.height * scale
        imageRect.set((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
        if (resetCrop) {
            // Start a little inside the photo so the corner handles are clearly visible and
            // read as "drag me" (at the photo's edge they blended into it).
            crop.set(imageRect)
            crop.inset(imageRect.width() * START_INSET, imageRect.height() * START_INSET)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val bmp = bitmap ?: return
        canvas.drawBitmap(bmp, null, imageRect, null)

        dimPath.reset()
        dimPath.fillType = Path.FillType.EVEN_ODD
        dimPath.addRect(imageRect, Path.Direction.CW)
        dimPath.addRoundRect(crop, radius, radius, Path.Direction.CW)
        canvas.drawPath(dimPath, dim)
        val half = frame.strokeWidth / 2f
        canvas.drawRoundRect(crop.left + half, crop.top + half, crop.right - half, crop.bottom - half, radius, radius, frame)

        // Corner handles: long, thick L-marks with a dark outline so they show on any photo
        val l = 28 * density
        val edge = handle.strokeWidth / 2f
        val (x0, y0, x1, y1) = listOf(crop.left + edge, crop.top + edge, crop.right - edge, crop.bottom - edge)
        canvas.drawLine(x0, y0 + l, x0, y0, handle); canvas.drawLine(x0, y0, x0 + l, y0, handle)
        canvas.drawLine(x1 - l, y0, x1, y0, handle); canvas.drawLine(x1, y0, x1, y0 + l, handle)
        canvas.drawLine(x0, y1 - l, x0, y1, handle); canvas.drawLine(x0, y1, x0 + l, y1, handle)
        canvas.drawLine(x1 - l, y1, x1, y1, handle); canvas.drawLine(x1, y1, x1, y1 - l, handle)
    }

    private companion object {
        /** The frame starts 6% inside each edge of the photo. */
        const val START_INSET = 0.06f
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (bitmap == null || locked) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                drag = hit(event.x, event.y)
                lastX = event.x
                lastY = event.y
                parent?.requestDisallowInterceptTouchEvent(drag != Drag.NONE)
                return drag != Drag.NONE
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - lastX
                val dy = event.y - lastY
                lastX = event.x
                lastY = event.y
                applyDrag(dx, dy)
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                drag = Drag.NONE
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun hit(x: Float, y: Float): Drag {
        fun near(px: Float, py: Float) = hypot(x - px, y - py) <= touchSlop
        return when {
            near(crop.left, crop.top) -> Drag.TOP_LEFT
            near(crop.right, crop.top) -> Drag.TOP_RIGHT
            near(crop.left, crop.bottom) -> Drag.BOTTOM_LEFT
            near(crop.right, crop.bottom) -> Drag.BOTTOM_RIGHT
            abs(x - crop.left) <= touchSlop && y in crop.top..crop.bottom -> Drag.LEFT
            abs(x - crop.right) <= touchSlop && y in crop.top..crop.bottom -> Drag.RIGHT
            abs(y - crop.top) <= touchSlop && x in crop.left..crop.right -> Drag.TOP
            abs(y - crop.bottom) <= touchSlop && x in crop.left..crop.right -> Drag.BOTTOM
            crop.contains(x, y) -> Drag.MOVE
            else -> Drag.NONE
        }
    }

    private fun applyDrag(dx: Float, dy: Float) {
        when (drag) {
            Drag.MOVE -> {
                val mx = dx.coerceIn(imageRect.left - crop.left, imageRect.right - crop.right)
                val my = dy.coerceIn(imageRect.top - crop.top, imageRect.bottom - crop.bottom)
                crop.offset(mx, my)
            }
            Drag.LEFT -> crop.left = (crop.left + dx).coerceIn(imageRect.left, crop.right - minSize)
            Drag.RIGHT -> crop.right = (crop.right + dx).coerceIn(crop.left + minSize, imageRect.right)
            Drag.TOP -> crop.top = (crop.top + dy).coerceIn(imageRect.top, crop.bottom - minSize)
            Drag.BOTTOM -> crop.bottom = (crop.bottom + dy).coerceIn(crop.top + minSize, imageRect.bottom)
            Drag.TOP_LEFT -> { drag = Drag.LEFT; applyDrag(dx, 0f); drag = Drag.TOP; applyDrag(0f, dy); drag = Drag.TOP_LEFT }
            Drag.TOP_RIGHT -> { drag = Drag.RIGHT; applyDrag(dx, 0f); drag = Drag.TOP; applyDrag(0f, dy); drag = Drag.TOP_RIGHT }
            Drag.BOTTOM_LEFT -> { drag = Drag.LEFT; applyDrag(dx, 0f); drag = Drag.BOTTOM; applyDrag(0f, dy); drag = Drag.BOTTOM_LEFT }
            Drag.BOTTOM_RIGHT -> { drag = Drag.RIGHT; applyDrag(dx, 0f); drag = Drag.BOTTOM; applyDrag(0f, dy); drag = Drag.BOTTOM_RIGHT }
            Drag.NONE -> Unit
        }
        // Keep the frame on the photo.
        crop.left = max(crop.left, imageRect.left)
        crop.top = max(crop.top, imageRect.top)
        crop.right = min(crop.right, imageRect.right)
        crop.bottom = min(crop.bottom, imageRect.bottom)
    }
}
