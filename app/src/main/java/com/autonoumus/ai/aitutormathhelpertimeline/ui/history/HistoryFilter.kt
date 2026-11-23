package com.autonoumus.ai.aitutormathhelpertimeline.ui.history

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Feature
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.FeatureGroup

/** Filter chips on History, and the category tag on each chat (Figma "History"). */
enum class HistoryFilter(@StringRes val label: Int, @DrawableRes val icon: Int) {
    ALL(R.string.history_all, R.drawable.ic_chip_all),
    SCAN(R.string.history_scan, R.drawable.ic_scan_20),
    ELITE(R.string.history_elite, R.drawable.ic_chip_elite),
    LANGUAGE(R.string.history_language, R.drawable.ic_chip_lg_translate),
    CHAT(R.string.history_chat, R.drawable.ic_chip_la_explain),
    AI_TOOLS(R.string.history_ai_tools, R.drawable.ic_chip_elite);

    fun matches(featureId: String): Boolean = this == ALL || of(featureId) == this

    companion object {
        /** The category a chat belongs to. */
        fun of(featureId: String): HistoryFilter {
            val feature = Feature.fromId(featureId) ?: return CHAT
            return when {
                feature == Feature.LANGUAGE -> LANGUAGE
                feature.group == FeatureGroup.SCAN -> SCAN
                feature.group == FeatureGroup.ELITE -> ELITE
                feature.group == FeatureGroup.CHAT -> CHAT
                else -> AI_TOOLS
            }
        }
    }
}
