package com.autonoumus.ai.aitutormathhelpertimeline.ui.common

import android.graphics.LinearGradient
import android.graphics.Shader
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.view.doOnLayout
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.databinding.ViewBottomNavBinding

/** The bottom bar from Figma, shared by the Tools, Scan and History screens. */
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
            NavItem(Tab.TOOLS, nav.navTools, nav.navToolsIcon, nav.navToolsLabel),
            NavItem(Tab.SCAN, nav.navScan, nav.navScanIcon, nav.navScanLabel),
            NavItem(Tab.HISTORY, nav.navHistory, nav.navHistoryIcon, nav.navHistoryLabel),
        )
        items.forEach { item ->
            val isSelected = item.tab == selected
            item.container.background =
                if (isSelected) AppCompatResources.getDrawable(context, R.drawable.bg_nav_item_selected) else null
            item.icon.setColorFilter(
                ContextCompat.getColor(context, if (isSelected) R.color.brand_01 else R.color.icon_unselected),
            )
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
        val container: android.view.View,
        val icon: android.widget.ImageView,
        val label: TextView,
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
