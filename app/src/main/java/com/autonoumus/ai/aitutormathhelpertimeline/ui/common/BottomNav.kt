package com.autonoumus.ai.aitutormathhelpertimeline.ui.common

import android.graphics.LinearGradient
import android.graphics.Shader
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.view.doOnLayout
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ViewBottomNavBinding

/** The bottom bar from Figma, shared by the Tools, Scan & Solve and History screens. */
object BottomNav {

    enum class Tab { TOOLS, SCAN, HISTORY }

    fun bind(
        nav: ViewBottomNavBinding,
        selected: Tab,
        onTab: (Tab) -> Unit,
        onTutor: () -> Unit,
    ) {
        val context = nav.root.context
        val items = listOf(
            // Selected icons for Scan & Solve and History come with those screens' designs;
            // until then the grey icon is tinted yellow when selected.
            NavItem(Tab.TOOLS, nav.navTools, nav.navToolsIcon, nav.navToolsLabel, R.drawable.ic_nav_tools, R.drawable.ic_nav_tools_selected),
            NavItem(Tab.SCAN, nav.navScan, nav.navScanIcon, nav.navScanLabel, R.drawable.ic_nav_scan, null),
            NavItem(Tab.HISTORY, nav.navHistory, nav.navHistoryIcon, nav.navHistoryLabel, R.drawable.ic_nav_history, null),
        )
        items.forEach { item ->
            val isSelected = item.tab == selected
            item.container.background =
                if (isSelected) AppCompatResources.getDrawable(context, R.drawable.bg_nav_item_selected) else null
            item.icon.clearColorFilter()
            when {
                !isSelected -> item.icon.setImageResource(item.iconRes)
                item.selectedIcon != null -> item.icon.setImageResource(item.selectedIcon)
                else -> {
                    item.icon.setImageResource(item.iconRes)
                    item.icon.setColorFilter(ContextCompat.getColor(context, R.color.brand_01))
                }
            }
            if (isSelected) {
                item.label.applyBrandGradient()
            } else {
                item.label.paint.shader = null
                item.label.setTextColor(ContextCompat.getColor(context, R.color.text_sub))
            }
            item.container.isSelected = isSelected
            item.container.setOnClickListener { if (!isSelected) onTab(item.tab) }
        }
        nav.navTutor.setOnClickListener { onTutor() }
    }

    private class NavItem(
        val tab: Tab,
        val container: View,
        val icon: ImageView,
        val label: TextView,
        @DrawableRes val iconRes: Int,
        @DrawableRes val selectedIcon: Int?,
    )
}

/** Paints the text with the Figma brand gradient (#E4FF01 to #50FF01, left to right). */
fun TextView.applyBrandGradient() {
    setTextColor(ContextCompat.getColor(context, R.color.white))
    doOnLayout {
        paint.shader = LinearGradient(
            0f, 0f, width.toFloat(), 0f,
            ContextCompat.getColor(context, R.color.brand_01),
            ContextCompat.getColor(context, R.color.brand_02),
            Shader.TileMode.CLAMP,
        )
        invalidate()
    }
}
