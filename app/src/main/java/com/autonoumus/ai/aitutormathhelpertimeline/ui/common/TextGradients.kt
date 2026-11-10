package com.autonoumus.ai.aitutormathhelpertimeline.ui.common

import android.graphics.LinearGradient
import android.graphics.Shader
import android.widget.TextView
import androidx.core.view.doOnLayout

/** Fills the text with a gradient, top-to-bottom when [vertical], else left-to-right. */
fun TextView.applyTextGradient(startColor: Int, endColor: Int, vertical: Boolean = true) {
    setTextColor(0xFFFFFFFF.toInt())
    doOnLayout {
        paint.shader = if (vertical) {
            LinearGradient(0f, 0f, 0f, height.toFloat(), startColor, endColor, Shader.TileMode.CLAMP)
        } else {
            LinearGradient(0f, 0f, width.toFloat(), 0f, startColor, endColor, Shader.TileMode.CLAMP)
        }
        invalidate()
    }
}
