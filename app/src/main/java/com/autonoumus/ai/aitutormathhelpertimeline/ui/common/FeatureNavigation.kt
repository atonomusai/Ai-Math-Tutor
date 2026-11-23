package com.autonoumus.ai.aitutormathhelpertimeline.ui.common

import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Feature
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.FeatureGroup
import com.autonoumus.ai.aitutormathhelpertimeline.ui.prompt.ToolPromptSheet

/** Opens the right first screen for a feature (tiles, Elite Tools sheet, History). */
fun Fragment.openFeature(feature: Feature) {
    val nav = findNavController()
    when {
        feature == Feature.LISTEN_TEXT -> nav.navigate(R.id.listenFragment)
        // These start with a sheet: a question, a YouTube link or a document.
        feature == Feature.BROWSING || feature == Feature.YOUTUBE || feature == Feature.FILE_UPLOAD ->
            ToolPromptSheet.show(this, feature)
        feature.group == FeatureGroup.SCAN -> nav.navigate(R.id.scanSolveFragment)
        feature.group == FeatureGroup.AI_TOOLS -> nav.navigate(R.id.toolFormFragment, bundleOf("featureId" to feature.id))
        else -> nav.navigate(R.id.chatFragment, bundleOf("featureId" to feature.id)) // AI Tutor, Santa AI
    }
}
