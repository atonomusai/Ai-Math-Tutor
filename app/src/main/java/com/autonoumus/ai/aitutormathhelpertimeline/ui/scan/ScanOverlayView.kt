package com.autonoumus.ai.aitutormathhelpertimeline.ui.scan

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * Figma "Subtract" over the camera: black at 90% everywhere except a rounded frame
 * (380 x 348 dp, radius 16, 16 dp from the sides), outlined 3 dp in brand purple (#AB58F4).
 */
class ScanOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val dim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(230, 0, 0, 0) }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3 * density
        color = Color.parseColor("#AB58F4")
    }
    private val path = Path()

    /** Top of the frame in dp from this view's top (Figma 249 − 48 status bar). */
    var frameTopDp = 201f
        set(value) { field = value; invalidate() }

    /** Frame height in dp (Figma 348); only smaller on very short screens. */
    var frameHeightDp = 348f
        set(value) { field = value; invalidate() }

    val frame = RectF()

    override fun onDraw(canvas: Canvas) {
        val side = 16 * density
        val height = frameHeightDp * density
        frame.set(side, frameTopDp * density, width - side, frameTopDp * density + height)
        val r = 16 * density
        path.reset()
        path.fillType = Path.FillType.EVEN_ODD
        path.addRect(0f, 0f, width.toFloat(), this.height.toFloat(), Path.Direction.CW)
        path.addRoundRect(frame, r, r, Path.Direction.CW)
        canvas.drawPath(path, dim)
        val half = border.strokeWidth / 2
        canvas.drawRoundRect(frame.left + half, frame.top + half, frame.right - half, frame.bottom - half, r, r, border)
    }
}
