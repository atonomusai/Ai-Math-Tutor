package com.autonoumus.ai.aitutormathhelpertimeline.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.view.TouchDelegate
import android.view.View
import android.widget.Toast
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import com.autonoumus.ai.aitutormathhelpertimeline.R

/** Opening web pages and widening small buttons. */
object Links {

    /**
     * Opens a web page (Privacy Policy, Terms, Guidelines) in a Chrome Custom Tab, so the student
     * comes straight back to the app with Back; falls back to any browser.
     */
    fun openWeb(context: Context, url: String) {
        val tab = CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(CustomTabColorSchemeParams.Builder().setToolbarColor(Color.BLACK).build())
            .setShowTitle(true)
            .build()
        try {
            tab.launchUrl(context, Uri.parse(url))
        } catch (e: ActivityNotFoundException) {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(context, R.string.settings_no_app, Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Gives a small icon button (24–36dp in Figma) a 48dp touch area without changing how it
     * looks. Call after the view is attached; uses its parent's TouchDelegate.
     */
    fun widenTouch(view: View, minDp: Int = 48) {
        val parent = view.parent as? View ?: return
        parent.post {
            val rect = Rect()
            view.getHitRect(rect)
            val min = (minDp * view.resources.displayMetrics.density).toInt()
            val dx = ((min - rect.width()) / 2).coerceAtLeast(0)
            val dy = ((min - rect.height()) / 2).coerceAtLeast(0)
            rect.inset(-dx, -dy)
            parent.touchDelegate = TouchDelegate(rect, view)
        }
    }
}
