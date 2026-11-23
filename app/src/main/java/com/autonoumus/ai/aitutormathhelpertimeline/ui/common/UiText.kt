package com.autonoumus.ai.aitutormathhelpertimeline.ui.common

import android.content.Context
import androidx.annotation.StringRes

/**
 * Text a ViewModel hands to the screen without holding a Context: either a string resource
 * (translated when shown) or text that is already final (a question, a feature name).
 */
sealed interface UiText {
    data class Res(@StringRes val id: Int) : UiText
    data class Plain(val text: String) : UiText

    fun resolve(context: Context): String = when (this) {
        is Res -> context.getString(id)
        is Plain -> text
    }
}
