package com.autonoumus.ai.aitutormathhelpertimeline.domain.model

/** Who wrote a chat message. Stored as "user" / "assistant" (also what the backend expects). */
enum class Role(val wire: String) {
    USER("user"),
    ASSISTANT("assistant");

    companion object {
        fun fromWire(value: String): Role = if (value == ASSISTANT.wire) ASSISTANT else USER
    }
}

/** A saved message of a conversation. */
data class ChatMessage(
    val id: Long,
    val conversationId: Long,
    val role: Role,
    val text: String,
    /** Photo kept on the phone for this message, if any. */
    val imagePath: String? = null,
    /** Name of the document sent with this message, if any. */
    val fileName: String? = null,
    /** 1 liked, -1 disliked, 0 none. */
    val feedback: Int = 0,
)

/** A saved conversation (one History row). */
data class Conversation(
    val id: Long,
    val featureId: String,
    val subtaskId: String?,
    val title: String,
    val isBookmarked: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
)

/** A conversation with the start of its latest answer, for History and Bookmarks. */
data class ConversationSummary(
    val conversation: Conversation,
    val preview: String?,
)

/** A document attached to a File Upload chat, kept on the phone for follow-up questions. */
data class AttachedDocument(val text: String, val name: String?)

/** One earlier turn sent with a question as chat memory. */
data class ChatTurn(val role: Role, val text: String)

/** Everything the AI needs to answer one question. */
data class ChatQuestion(
    val featureId: String,
    val history: List<ChatTurn>,
    val subtask: String? = null,
    /** Photo on the phone to send with the question. */
    val imagePath: String? = null,
    val fileText: String? = null,
    val youtubeUrl: String? = null,
    val targetLanguage: String? = null,
    val appLanguage: String? = null,
    val options: Map<String, String>? = null,
)

/** A web page the answer used (Browsing Chat). */
data class AnswerSource(val title: String, val url: String)

/** What arrives while an answer streams in. The stream ends after [Done] or [Error]. */
sealed interface AnswerEvent {
    data class Started(val provider: String, val model: String, val usedToday: Int, val dailyLimit: Int) : AnswerEvent
    data class Sources(val items: List<AnswerSource>) : AnswerEvent
    data class Delta(val text: String) : AnswerEvent
    data class Done(val finish: String) : AnswerEvent

    /**
     * code: "limit_reached" (today's free questions used; they come back at [resetAt]), "busy",
     * "interrupted", "blocked", "empty", "bad_request", "unauthorized", "network", "server".
     */
    data class Error(val code: String, val message: String, val resetAt: String? = null) : AnswerEvent {
        val isLimitReached get() = code == LIMIT_REACHED

        companion object {
            const val LIMIT_REACHED = "limit_reached"
        }
    }
}
