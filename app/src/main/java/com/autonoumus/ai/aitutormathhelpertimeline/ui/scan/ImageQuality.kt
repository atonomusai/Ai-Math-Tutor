package com.autonoumus.ai.aitutormathhelpertimeline.ui.scan

import android.graphics.Bitmap
import android.graphics.Color

/**
 * Quick photo check before a scan is sent: a near-empty page (no text, no drawing) and a very
 * blurry photo. Runs on a small copy (about 256 px wide), so it takes a few milliseconds.
 * Used only together with "the phone found no text", so a sharp photo of any script is never stopped.
 */
data class ImageQuality(val edgeShare: Float, val sharpness: Float) {

    /** Almost nothing on the page (an empty lined sheet, a wall, a table top). */
    val blank: Boolean get() = edgeShare < BLANK_EDGES

    /** Too blurry to read. */
    val blurry: Boolean get() = sharpness < BLURRY

    companion object {
        private const val SIZE = 256
        private const val BLANK_EDGES = 0.025f
        private const val BLURRY = 25f
        private const val EDGE = 28

        /** Must not run on the main thread. */
        fun of(photo: Bitmap): ImageQuality {
            val w = SIZE.coerceAtMost(photo.width)
            val h = (photo.height * w / photo.width.toFloat()).toInt().coerceAtLeast(3)
            val small = Bitmap.createScaledBitmap(photo, w, h, true)
            val px = IntArray(w * h)
            small.getPixels(px, 0, w, 0, 0, w, h)
            if (small !== photo) small.recycle()
            val gray = IntArray(px.size) { val c = px[it]; (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000 }
            var edges = 0
            var sum = 0.0
            var sumSq = 0.0
            var n = 0
            for (y in 1 until h - 1) for (x in 1 until w - 1) {
                val i = y * w + x
                // Laplacian: how much each pixel differs from its four neighbours.
                val lap = 4 * gray[i] - gray[i - 1] - gray[i + 1] - gray[i - w] - gray[i + w]
                if (kotlin.math.abs(lap) > EDGE) edges++
                sum += lap
                sumSq += lap.toDouble() * lap
                n++
            }
            if (n == 0) return ImageQuality(1f, Float.MAX_VALUE)
            val mean = sum / n
            val variance = (sumSq / n - mean * mean).toFloat()
            return ImageQuality(edges / n.toFloat(), variance)
        }
    }
}
