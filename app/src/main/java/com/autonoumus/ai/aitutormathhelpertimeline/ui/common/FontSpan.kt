package com.autonoumus.ai.aitutormathhelpertimeline.ui.common

import android.graphics.Typeface
import android.text.TextPaint
import android.text.style.MetricAffectingSpan

/** Uses a font file (e.g. DM Sans SemiBold) for part of a text. TypefaceSpan(Typeface) needs API 28. */
class FontSpan(private val typeface: Typeface) : MetricAffectingSpan() {
    override fun updateDrawState(tp: TextPaint) {
        tp.typeface = typeface
    }

    override fun updateMeasureState(tp: TextPaint) {
        tp.typeface = typeface
    }
}
