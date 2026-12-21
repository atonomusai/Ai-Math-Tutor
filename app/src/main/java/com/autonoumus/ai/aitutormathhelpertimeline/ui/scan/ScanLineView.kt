package com.autonoumus.ai.aitutormathhelpertimeline.ui.scan

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator

/**
 * "Scanning..." line (Figma group 2086:9327): a 3 dp red line (#EF4444) fading out at both ends,
 * with a soft red glow under it (32 dp, 50%, Gaussian blur 12). The view is 80 dp tall and the line
 * sits 24 dp from its top, like the Figma export; [start] sweeps it over the photo until [stop].
 */
class ScanLineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 3 * density }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        alpha = 128
        // Figma stdDeviation 12 -> Android blur radius (sigma = 0.57735 * radius + 0.5)
        maskFilter = BlurMaskFilter((12 - 0.5f) / 0.57735f * density, BlurMaskFilter.Blur.NORMAL)
    }
    private var animator: ValueAnimator? = null

    /** Where the line sits inside this view (dp from the top). */
    val lineOffset: Float get() = LINE_Y * density

    init {
        // BlurMaskFilter needs a software layer; the view is small, so this is cheap.
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val colors = intArrayOf(TRANSPARENT_RED, RED, TRANSPARENT_RED)
        linePaint.shader = LinearGradient(0f, 0f, w.toFloat(), 0f, colors, null, Shader.TileMode.CLAMP)
        val glowInset = GLOW_INSET * density
        glowPaint.shader = LinearGradient(glowInset, 0f, w - glowInset, 0f, colors, null, Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        val y = LINE_Y * density
        val glowInset = GLOW_INSET * density
        canvas.drawRect(glowInset, y, width - glowInset, y + GLOW_HEIGHT * density, glowPaint)
        canvas.drawLine(0f, y, width.toFloat(), y, linePaint)
    }

    /** Sweeps the line from the top to the bottom of a [travel]-px tall photo and back, until [stop]. */
    fun start(travel: Float) {
        stop()
        visibility = VISIBLE
        val from = -lineOffset
        translationY = from
        animator = ValueAnimator.ofFloat(from, from + travel).apply {
            duration = SWEEP_MS
            interpolator = AccelerateDecelerateInterpolator()
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { translationY = it.animatedValue as Float }
            start()
        }
    }

    fun stop() {
        animator?.cancel()
        animator = null
        visibility = GONE
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    private companion object {
        const val LINE_Y = 24f
        const val GLOW_HEIGHT = 32f
        const val GLOW_INSET = 13f
        const val SWEEP_MS = 1400L
        val RED = Color.parseColor("#EF4444")
        val TRANSPARENT_RED = Color.argb(0, 0xEF, 0x44, 0x44)
    }
}
