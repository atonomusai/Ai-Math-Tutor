package com.autonoumus.ai.aitutormathhelpertimeline.core.util

import android.content.Context
import android.content.res.Configuration
import android.util.DisplayMetrics
import android.view.WindowManager
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Makes every screen look like the Figma design (412 dp wide) on any phone or tablet, 5" to 8":
 * the screen's density is changed so its short side is exactly 412 dp. All dp and sp values in
 * the layouts then scale together with the screen, so spacing, text and images keep the same
 * proportions as Figma instead of showing more or less content.
 *
 * Text follows the phone's font size setting up to [MAX_FONT_SCALE] so the layout does not break.
 */
object DesignScale {

    const val DESIGN_WIDTH_DP = 412f
    private const val MAX_FONT_SCALE = 1.15f

    fun wrap(base: Context): Context = runCatching { scaled(base) }.getOrDefault(base)

    private fun scaled(base: Context): Context {
        val config = Configuration(base.resources.configuration)
        val shortSidePx = screenShortSidePx(base)
        if (shortSidePx <= 0) return base
        val densityDpi = (shortSidePx / DESIGN_WIDTH_DP * DisplayMetrics.DENSITY_DEFAULT).roundToInt()
        val scale = densityDpi / config.densityDpi.toFloat()
        config.densityDpi = densityDpi
        config.screenWidthDp = (config.screenWidthDp / scale).roundToInt()
        config.screenHeightDp = (config.screenHeightDp / scale).roundToInt()
        config.smallestScreenWidthDp = DESIGN_WIDTH_DP.toInt()
        config.fontScale = min(config.fontScale, MAX_FONT_SCALE)
        return base.createConfigurationContext(config)
    }

    private fun screenShortSidePx(context: Context): Int {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && wm != null) {
            val bounds = wm.maximumWindowMetrics.bounds
            min(bounds.width(), bounds.height())
        } else {
            val dm = context.resources.displayMetrics
            min(dm.widthPixels, dm.heightPixels)
        }
    }
}
