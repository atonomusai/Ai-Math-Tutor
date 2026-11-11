package com.autonoumus.ai.aitutormathhelpertimeline.ui.common

import androidx.core.os.bundleOf
import androidx.navigation.NavController
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.core.model.Feature
import com.autonoumus.ai.aitutormathhelpertimeline.core.model.FeatureGroup

/** Opens the right first screen for a feature (tiles, Elite Tools sheet, History). */
fun NavController.openFeature(feature: Feature) {
    when {
        feature == Feature.LISTEN_TEXT -> navigate(R.id.listenFragment)
        feature.group == FeatureGroup.SCAN -> navigate(R.id.scanSolveFragment)
        feature.group == FeatureGroup.AI_TOOLS -> navigate(R.id.toolFormFragment, bundleOf("featureId" to feature.id))
        else -> navigate(R.id.chatFragment, bundleOf("featureId" to feature.id)) // chat-style features
    }
}
