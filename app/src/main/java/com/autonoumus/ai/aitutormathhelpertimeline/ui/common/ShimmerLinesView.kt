package com.autonoumus.ai.aitutormathhelpertimeline.ui.common

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator

/**
 * "Thinking" placeholder for an answer that hasn't started yet (like ChatGPT): a few rounded grey
 * lines of different lengths with a light band sweeping across them. Animates only while visible
 * and attached; when the phone's animations are turned off, the lines stay still.
 */
class ShimmerLinesView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    /** Length of each line as a share of the width (Figma-like: long, shorter, longest). */
    var lineWidths: FloatArray = floatArrayOf(0.92f, 0.66f, 0.98f)
        set(value) { field = value; requestLayout() }

    private val density = resources.displayMetrics.density
    private val lineHeight = 12 * density
    private val gap = 10 * density
    private val radius = lineHeight / 2

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val shaderMatrix = Matrix()
    private var shader: LinearGradient? = null
    private var progress = 0f

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1_300
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            progress = it.animatedValue as Float
            invalidate()
        }
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val lines = lineWidths.size
        val h = (lines * lineHeight + (lines - 1) * gap).toInt() + paddingTop + paddingBottom
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), resolveSize(h, heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // A light band about 40% of the width wide, on the base colour of the lines.
        shader = LinearGradient(
            0f, 0f, w * BAND, 0f,
            intArrayOf(BASE, HIGHLIGHT, BASE),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        paint.shader = shader
    }

    override fun onDraw(canvas: Canvas) {
        val w = (width - paddingLeft - paddingRight).toFloat()
        if (w <= 0f) return
        // The band travels from fully left of the view to fully right of it (left to right; mirrored in RTL).
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val travel = -width * BAND + (width * (1 + BAND)) * progress
        shaderMatrix.setTranslate(if (rtl) width - travel - width * BAND else travel, 0f)
        shader?.setLocalMatrix(shaderMatrix)
        var top = paddingTop.toFloat()
        for (share in lineWidths) {
            val lineW = w * share
            val left = if (rtl) paddingLeft + w - lineW else paddingLeft.toFloat()
            rect.set(left, top, left + lineW, top + lineHeight)
            canvas.drawRoundRect(rect, radius, radius, paint)
            top += lineHeight + gap
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateAnimation()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateAnimation()
    }

    private fun updateAnimation() {
        // Android 8+ can tell when the phone's animations are turned off; then the lines stay still.
        val animationsOn = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()
        val run = isAttachedToWindow && isShown && animationsOn
        if (run && !animator.isStarted) animator.start() else if (!run) animator.cancel()
    }

    private companion object {
        /** White at 8% (the lines) and 24% (the moving band), for the dark chat background. */
        const val BASE = 0x14FFFFFF
        const val HIGHLIGHT = 0x3DFFFFFF
        const val BAND = 0.4f
    }
}
