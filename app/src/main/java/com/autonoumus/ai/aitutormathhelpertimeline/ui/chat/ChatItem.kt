package com.autonoumus.ai.aitutormathhelpertimeline.ui.chat

/** One row in the chat list. */
sealed interface ChatItem {
    val key: String

    /** AI Tutor's greeting bubble. */
    data class Welcome(val text: String, val fullWidth: Boolean = false) : ChatItem {
        override val key = "welcome"
    }

    /** A tappable suggested question (Santa AI). */
    data class Suggestion(val text: String) : ChatItem {
        override val key = "s$text"
    }

    /** The student's question (title row, optional photo, text). */
    data class User(
        val id: Long,
        val title: String,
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
        val title: String,
        val text: String,
        val streaming: Boolean = false,
        /** 1 liked, -1 disliked, 0 none */
        val feedback: Int = 0,
        val isLast: Boolean = false,
        val error: Boolean = false,
    ) : ChatItem {
        override val key = "a$id"
    }
}
