package com.autonoumus.ai.aitutormathhelpertimeline.ui.chat

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.PhotoStore
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.TextExporter
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.AnswerEvent
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.AttachedDocument
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.ChatMessage
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.ChatQuestion
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.ChatTurn
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Feature
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.FeatureGroup
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Role
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.YoutubeLink
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.ChatRepository
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.ConversationRepository
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.UserPreferencesRepository
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.AppLanguages
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.PendingInput
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.UiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One-off things the screen should do. */
sealed interface ChatUiEvent {
    data class Toast(val textRes: Int) : ChatUiEvent
    data class LimitReached(val resetAt: String?) : ChatUiEvent
    /** "Thanks for using" review sheet, shown once. */
    data object AskForReview : ChatUiEvent
}

/**
 * Runs one conversation: sends questions to the AI, streams the answer into the list, and keeps
 * both in the chat history. Arguments come from the navigation bundle: featureId,
 * conversationId, subtask, prompt, imagePath, youtubeUrl, targetLanguage, fileName.
 *
 * Holds no Context: texts reach the screen as [UiText] and string resource ids.
 */
@HiltViewModel
class ChatViewModel @Inject constructor(
    private val state: SavedStateHandle,
    private val chat: ChatRepository,
    private val history: ConversationRepository,
    private val preferences: UserPreferencesRepository,
    private val photos: PhotoStore,
    private val exporter: TextExporter,
    pending: PendingInput,
) : ViewModel() {

    val feature: Feature = Feature.fromId(state.get<String>(ARG_FEATURE).orEmpty()) ?: Feature.AI_TUTOR
    private val subtask: String? = state.get<String>(ARG_SUBTASK)
    private var youtubeUrl: String? = state.get<String>(ARG_YOUTUBE)
    private val targetLanguage: String? = state.get<String>(ARG_TARGET_LANGUAGE)
    private val pendingInput = pending.take()
    private var fileText: String? = pendingInput.first
    private val options: Map<String, String>? = pendingInput.second
    private var photoPath: String? = state.get<String>(ARG_IMAGE)
    /** Attached document's name, shown on the first question (File Upload). */
    private var fileName: String? = state.get<String>(ARG_FILE_NAME)

    private val _items = MutableStateFlow<List<ChatItem>>(emptyList())
    val items: StateFlow<List<ChatItem>> = _items.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _bookmarked = MutableStateFlow(false)
    val bookmarked: StateFlow<Boolean> = _bookmarked.asStateFlow()

    /** One-off events, delivered once even across rotation (Channel, not SharedFlow). */
    private val _events = Channel<ChatUiEvent>(Channel.BUFFERED)
    val events: Flow<ChatUiEvent> = _events.receiveAsFlow()

    /** Reading voice chosen in Settings > Change Voice. */
    /** Read with `.value` when an answer is spoken, so it is kept up to date eagerly. */
    val voiceId: StateFlow<String?> = preferences.defaultVoice
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private var conversationId: Long = state.get<Long>(ARG_CONVERSATION) ?: NO_CONVERSATION
    private var streamJob: Job? = null
    private var tempId = -1L

    /** Browsing, YouTube and File Upload show the question itself as the card title (Figma). */
    private val questionAsTitle = feature == Feature.BROWSING || feature == Feature.YOUTUBE || feature == Feature.FILE_UPLOAD
    private val aiTitle: UiText = when {
        feature.group == FeatureGroup.AI_TOOLS -> UiText.Plain(feature.title)
        feature.group == FeatureGroup.SCAN && feature != Feature.SCAN_TRANSLATE -> UiText.Plain(feature.title)
        else -> UiText.Res(
            when (feature) {
                Feature.AI_TUTOR -> R.string.nav_ai_tutor
                Feature.SCAN_TRANSLATE -> R.string.chat_answer_title_translate
                Feature.BROWSING, Feature.YOUTUBE, Feature.FILE_UPLOAD -> R.string.chat_answer_title_reply
                Feature.SANTA -> R.string.tool_santa_title
                else -> R.string.chat_answer_title_default
            },
        )
    }

    init {
        viewModelScope.launch {
            if (conversationId > 0) {
                loadSaved()
            } else {
                _items.value = greeting()
                val prompt = state.get<String>(ARG_PROMPT)
                if (!prompt.isNullOrBlank() || photoPath != null || fileText != null || youtubeUrl != null) {
                    send(prompt.orEmpty())
                }
            }
        }
    }

    /** AI Tutor's hello, or Santa's greeting with suggestions (Figma 2183:11841). */
    private fun greeting(): List<ChatItem> = when (feature) {
        Feature.AI_TUTOR -> listOf(ChatItem.Welcome(UiText.Res(R.string.chat_hello)))
        Feature.SANTA -> listOf(ChatItem.Welcome(UiText.Res(R.string.santa_hello), fullWidth = true)) +
            List(SANTA_SUGGESTIONS) { ChatItem.Suggestion(it) }
        else -> emptyList()
    }

    private suspend fun loadSaved() {
        val conversation = history.getConversation(conversationId) ?: return
        _bookmarked.value = conversation.isBookmarked
        val saved = history.getMessages(conversationId)
        // The document and link stay with the chat so follow-up questions still work.
        history.loadDocument(conversationId)?.let { doc ->
            fileText = doc.text
            fileName = doc.name
        }
        if (youtubeUrl == null && feature == Feature.YOUTUBE) {
            youtubeUrl = saved.firstNotNullOfOrNull { m -> if (m.role == Role.USER) YoutubeLink.find(m.text) else null }
        }
        val firstUser = saved.firstOrNull { it.role == Role.USER }?.id
        val documentName = fileName
        val items = saved.map { m ->
            when (m.role) {
                // Photos stay on the phone; if one is gone (e.g. restored on a new phone) the text still shows.
                Role.USER -> userItem(
                    m.id, m.text, m.imagePath?.takeIf { photoExists(it) },
                    m.fileName ?: documentName.takeIf { m.id == firstUser },
                )
                Role.ASSISTANT -> ChatItem.Ai(m.id, aiTitle, m.text, feedback = m.feedback)
            }
        }
        _items.value = items.markLast()
        fileName = null
    }

    private suspend fun photoExists(path: String): Boolean = photos.exists(path)

    private fun userItem(id: Long, text: String, photo: String?, file: String?) =
        ChatItem.User(
            id = id,
            title = UiText.Plain(if (questionAsTitle) text else feature.title),
            text = text,
            photoPath = photo,
            fileName = file,
            questionAsTitle = questionAsTitle,
            bubble = feature == Feature.AI_TUTOR || feature == Feature.SANTA,
        )

    /** Sends a question (also used for the first question that opens the screen). */
    fun send(text: String) {
        if (_busy.value) return
        val question = text.trim()
        val photo = photoPath
        if (question.isEmpty() && photo == null && fileText == null && youtubeUrl == null) return
        // YouTube Summary: a link typed in the chat becomes the video to talk about.
        if (feature == Feature.YOUTUBE) YoutubeLink.find(question)?.let { youtubeUrl = it }
        if (feature == Feature.YOUTUBE && youtubeUrl == null) {
            _events.trySend(ChatUiEvent.Toast(R.string.prompt_youtube_invalid))
            return
        }
        val file = fileName
        _busy.value = true
        viewModelScope.launch {
            val shown = question.ifEmpty { youtubeUrl.orEmpty() }
            val saved = try {
                save(Role.USER, shown, title = file ?: question, photo = photo, file = file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Saving on the phone failed (e.g. storage full): don't leave the screen stuck.
                _busy.value = false
                _events.send(ChatUiEvent.Toast(R.string.request_failed))
                return@launch
            }
            _items.update { list ->
                (list.filterNot { it is ChatItem.Suggestion } + userItem(saved.id, shown, saved.imagePath ?: photo, file)).markLast()
            }
            fileName = null
            photoPath = null
            ask(photo)
        }
    }

    /** "+" in the chat: the picked photo is prepared off the main thread, then sent with [text]. */
    fun sendPhoto(uri: Uri, text: String) {
        if (_busy.value) return
        viewModelScope.launch {
            val path = photos.importPhoto(uri) ?: return@launch
            photoPath = path
            send(text)
        }
    }

    /** Answers the last question again. */
    fun regenerate(item: ChatItem.Ai) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            if (item.id > 0) history.deleteMessage(item.id)
            _items.update { list -> list.filterNot { it.key == item.key } }
            ask(photo = null)
        }
    }

    /** Streams the answer to the last question into the list. */
    private fun ask(photo: String?) {
        val turns = _items.value.mapNotNull {
            when (it) {
                is ChatItem.User -> ChatTurn(Role.USER, it.text)
                is ChatItem.Ai -> if (!it.error && it.text.isNotEmpty()) ChatTurn(Role.ASSISTANT, it.text) else null
                is ChatItem.Welcome, is ChatItem.Suggestion -> null
            }
        }.takeLast(MEMORY_TURNS)
        val first = turns.count { it.role == Role.USER } <= 1

        val streamingId = tempId--
        _items.update { (it + ChatItem.Ai(streamingId, aiTitle, "", streaming = true)).markLast() }
        _busy.value = true

        val question = ChatQuestion(
            featureId = feature.id,
            history = turns,
            subtask = subtask,
            imagePath = photo,
            // File Upload needs the document on every question; other tools only on the first.
            fileText = if (first || feature == Feature.FILE_UPLOAD) fileText else null,
            youtubeUrl = youtubeUrl,
            targetLanguage = targetLanguage,
            appLanguage = AppLanguages.replyLanguage(),
            options = options,
        )
        streamJob = viewModelScope.launch {
            val answer = StringBuilder()
            var failed: AnswerEvent.Error? = null
            try {
                chat.streamAnswer(question).collect { event ->
                    when (event) {
                        is AnswerEvent.Delta -> {
                            answer.append(event.text)
                            val text = answer.toString()
                            updateAi(streamingId) { it.copy(text = text) }
                        }
                        is AnswerEvent.Error -> failed = event
                        else -> Unit
                    }
                }
                val error = failed
                if (error != null && answer.isEmpty()) {
                    updateAi(streamingId) { it.copy(text = error.message, streaming = false, error = true) }
                    if (error.isLimitReached) _events.trySend(ChatUiEvent.LimitReached(error.resetAt))
                } else {
                    val saved = save(Role.ASSISTANT, answer.toString())
                    _items.update { list ->
                        list.map { if (it is ChatItem.Ai && it.id == streamingId) it.copy(id = saved.id, streaming = false) else it }
                            .markLast()
                    }
                }
            } finally {
                _busy.value = false
            }
        }
    }

    fun setFeedback(item: ChatItem.Ai, value: Int) {
        updateAi(item.id) { it.copy(feedback = value) }
        if (value != 0) _events.trySend(ChatUiEvent.Toast(R.string.chat_feedback_thanks))
        if (item.id > 0) viewModelScope.launch { history.setFeedback(item.id, value) }
    }

    fun toggleBookmark() {
        if (conversationId <= 0) return
        viewModelScope.launch {
            val now = !_bookmarked.value
            history.setBookmarked(conversationId, now)
            _bookmarked.value = now
            _events.trySend(ChatUiEvent.Toast(if (now) R.string.chat_saved else R.string.chat_unsaved))
        }
    }

    /** After an answer is copied: the review sheet, the first time only. */
    fun onAnswerCopied() {
        viewModelScope.launch {
            if (preferences.reviewAsked.first()) return@launch
            preferences.setReviewAsked()
            _events.send(ChatUiEvent.AskForReview)
        }
    }

    /** "Export message": writes the answer to the file the student picked. */
    fun exportAnswer(uri: Uri, text: String) {
        viewModelScope.launch {
            if (exporter.write(uri, text)) _events.send(ChatUiEvent.Toast(R.string.msg_exported))
        }
    }

    fun shareText(): String = _items.value.joinToString("\n\n") {
        when (it) {
            is ChatItem.User -> "Q: ${it.text}"
            is ChatItem.Ai -> it.text
            is ChatItem.Welcome, is ChatItem.Suggestion -> ""
        }
    }.trim()

    // --- helpers ---

    private fun updateAi(id: Long, change: (ChatItem.Ai) -> ChatItem.Ai) {
        _items.update { list -> list.map { if (it is ChatItem.Ai && it.id == id) change(it) else it } }
    }

    private fun List<ChatItem>.markLast(): List<ChatItem> {
        val lastAi = indexOfLast { it is ChatItem.Ai }
        return mapIndexed { i, item -> if (item is ChatItem.Ai) item.copy(isLast = i == lastAi) else item }
    }

    /** Saves a message, creating the conversation on the first one. */
    private suspend fun save(
        role: Role,
        content: String,
        title: String = "",
        photo: String? = null,
        file: String? = null,
    ): ChatMessage {
        if (conversationId <= 0) {
            conversationId = history.createConversation(
                featureId = feature.id,
                subtaskId = subtask,
                title = title.ifBlank { feature.title }.take(TITLE_MAX),
            )
            state[ARG_CONVERSATION] = conversationId
            // File Upload keeps the document with the chat (on the phone only) for follow-ups.
            val text = fileText
            if (feature == Feature.FILE_UPLOAD && text != null) {
                history.saveDocument(conversationId, AttachedDocument(text, fileName))
            }
        }
        return history.addMessage(conversationId, role, content, photoPath = photo, fileName = file)
    }

    companion object {
        const val ARG_FEATURE = "featureId"
        const val ARG_CONVERSATION = "conversationId"
        const val ARG_SUBTASK = "subtask"
        const val ARG_PROMPT = "prompt"
        const val ARG_IMAGE = "imagePath"
        const val ARG_YOUTUBE = "youtubeUrl"
        const val ARG_TARGET_LANGUAGE = "targetLanguage"
        const val ARG_FILE_NAME = "fileName"

        private const val NO_CONVERSATION = -1L
        /** Earlier turns sent with each question as memory. */
        private const val MEMORY_TURNS = 20
        private const val TITLE_MAX = 80
        /** Items in R.array.santa_suggestions (same count in every language). */
        private const val SANTA_SUGGESTIONS = 4
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
