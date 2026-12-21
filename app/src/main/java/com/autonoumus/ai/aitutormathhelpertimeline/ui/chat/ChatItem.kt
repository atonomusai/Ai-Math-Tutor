package com.autonoumus.ai.aitutormathhelpertimeline.ui.chat

import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.UiText

/** One row in the chat list. */
sealed interface ChatItem {
    val key: String

    /** AI Tutor's greeting bubble. */
    data class Welcome(val text: UiText, val fullWidth: Boolean = false) : ChatItem {
        override val key = "welcome"
    }

    /**
     * A tappable suggested question under the greeting: item [index] of the string array [list]
     * (R.array.santa_suggestions for Santa AI, R.array.tutor_suggestions for AI Tutor).
     */
    data class Suggestion(@ArrayRes val list: Int, val index: Int) : ChatItem {
        override val key = "s$index"
    }

    /** The student's question (title row, optional photo, text). */
    data class User(
        val id: Long,
        val title: UiText,
        val text: String,
        val photoPath: String? = null,
        /** Name of the attached document (File Upload). */
        val fileName: String? = null,
        /** The question is shown as the card title, with no text below (Browsing, YouTube, File Upload). */
        val questionAsTitle: Boolean = false,
        /** AI Tutor and Santa AI show the message as a right-aligned bubble. */
        val bubble: Boolean = false,
    ) : ChatItem {
        override val key = "u$id"
    }

    /** An AI answer. [streaming] = still arriving; actions are hidden until it is done. */
    data class Ai(
        val id: Long,
        val title: UiText,
        val text: String,
        val streaming: Boolean = false,
        /** 1 liked, -1 disliked, 0 none */
        val feedback: Int = 0,
        val isLast: Boolean = false,
        val error: Boolean = false,
        /** Shown under the loading lines until the first words arrive ("Searching the web…"). 0 = none. */
        @StringRes val status: Int = 0,
        /** Interactive Trivia: the finished answer is drawn as a tappable quiz. */
        val quiz: Boolean = false,
    ) : ChatItem {
        override val key = "a$id"
    }
}
