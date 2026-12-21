package com.autonoumus.ai.aitutormathhelpertimeline.ui.common

import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import androidx.core.graphics.ColorUtils
import com.autonoumus.ai.aitutormathhelpertimeline.R
import org.xmlpull.v1.XmlPullParser
import kotlin.math.min

/**
 * Figma "Glass" effect (light angle -45°, intensity 0.8) for chips, pills, cards and round icon
 * backgrounds. Matches Figma's render over the app's black background:
 * - fill: white 10% at the top, 12.5% at the bottom;
 * - a thin light rim: 20% white on the top and left edges, 8% on the bottom and right, so the
 *   edge just shows without looking like a border.
 * Figma's background blur is not drawn: these surfaces sit on plain dark backgrounds.
 *
 * Use from XML (API 24+):
 * `<drawable class="com.autonoumus.ai.aitutormathhelpertimeline.ui.common.GlassDrawable"
 *     app:glassCornerRadius="12dp" />`
 */
class GlassDrawable() : Drawable() {

    private var cornerRadius = 0f
    private var oval = false
    private var fillColor = DEFAULT_FILL
    private var rimWidth = 1f

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shape = RectF()
    private var radius = 0f
    private var alphaValue = 255

    constructor(resources: Resources, cornerRadiusDp: Float, oval: Boolean = false) : this() {
        val density = resources.displayMetrics.density
        cornerRadius = cornerRadiusDp * density
        this.oval = oval
        rimWidth = RIM_WIDTH_DP * density
    }

    override fun inflate(r: Resources, parser: XmlPullParser, attrs: AttributeSet, theme: Resources.Theme?) {
        super.inflate(r, parser, attrs, theme)
        val a = if (theme != null) {
            theme.obtainStyledAttributes(attrs, R.styleable.GlassDrawable, 0, 0)
        } else {
            r.obtainAttributes(attrs, R.styleable.GlassDrawable)
        }
        cornerRadius = a.getDimension(R.styleable.GlassDrawable_glassCornerRadius, 0f)
        oval = a.getInt(R.styleable.GlassDrawable_glassShape, 0) == 1
        fillColor = a.getColor(R.styleable.GlassDrawable_glassFill, DEFAULT_FILL)
        a.recycle()
        rimWidth = RIM_WIDTH_DP * r.displayMetrics.density
        rimPaint.strokeWidth = rimWidth
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return
        rimPaint.strokeWidth = rimWidth
        val inset = rimWidth / 2f
        shape.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset)
        radius = if (oval) min(w, h) / 2f else min(cornerRadius, min(w, h) / 2f)

        val bottomFill = ColorUtils.setAlphaComponent(fillColor, min(255, (android.graphics.Color.alpha(fillColor) * 1.25f).toInt()))
        fillPaint.shader = LinearGradient(
            0f, bounds.top.toFloat(), 0f, bounds.bottom.toFloat(),
            fillColor, bottomFill, Shader.TileMode.CLAMP,
        )

        // Split the rim along the bottom-left -> top-right diagonal: top + left edges bright,
        // bottom + right edges softer. The gradient runs along the diagonal's normal (h, w).
        val split = (w * h) / (w * w + h * h)
        val soft = 0.04f
        rimPaint.shader = LinearGradient(
            bounds.left.toFloat(), bounds.top.toFloat(),
            bounds.left + h, bounds.top + w,
            intArrayOf(RIM_LIGHT, RIM_LIGHT, RIM_SOFT, RIM_SOFT),
            floatArrayOf(0f, (split - soft).coerceAtLeast(0f), (split + soft).coerceAtMost(1f), 1f),
            Shader.TileMode.CLAMP,
        )
    }

    override fun draw(canvas: Canvas) {
        if (shape.isEmpty) return
        if (oval) {
            canvas.drawOval(shape, fillPaint)
            canvas.drawOval(shape, rimPaint)
        } else {
            canvas.drawRoundRect(shape, radius, radius, fillPaint)
            canvas.drawRoundRect(shape, radius, radius, rimPaint)
        }
    }

    /** Lets clipToOutline, elevation and ripples follow the rounded shape. */
    override fun getOutline(outline: Outline) {
        val b = bounds
        if (oval) outline.setOval(b) else outline.setRoundRect(b, min(cornerRadius, min(b.width(), b.height()) / 2f))
        outline.alpha = 0f
    }

    override fun setAlpha(alpha: Int) {
        alphaValue = alpha
        fillPaint.alpha = alpha
        rimPaint.alpha = alpha
        invalidateSelf()
    }

    override fun getAlpha(): Int = alphaValue

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        rimPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private companion object {
        const val DEFAULT_FILL = 0x1AFFFFFF   // Transparent BG 2
        const val RIM_WIDTH_DP = 0.75f
        // Kept subtle on purpose: a hint of an edge, not a border.
        const val RIM_LIGHT = 0x33FFFFFF      // top / left edge, 20% white
        const val RIM_SOFT = 0x14FFFFFF       // bottom / right edge, 8% white
    }
}
