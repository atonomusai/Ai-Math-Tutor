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
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.DocumentContextRepository
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.FeedbackRepository
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.FeedbackMessage
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.UserPreferencesRepository
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.AppLanguages
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.PendingInput
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.UiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    /** Google Play's in-app review, after the first liked answer. */
    data object AskForReview : ChatUiEvent
    /** No answer after a long wait: the card shows an error with Try again. */
    data class TimedOut(val answerId: Long) : ChatUiEvent
    /** The reply was cut off (a word or less). */
    data class ShortAnswer(val answerId: Long) : ChatUiEvent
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
    private val documents: DocumentContextRepository,
    private val feedback: FeedbackRepository,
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
    /** The tool form sent only a file (no question): the first answer works on the whole document. */
    private val documentOnly: Boolean = state.get<Boolean>(ARG_DOCUMENT_ONLY) ?: false
    /** Mode chosen in the tool form ("Interactive Trivia · Beginner"), shown on the student's first card. */
    private val modeLabel: String? = state.get<String>(ARG_MODE_LABEL)
    /** Interactive Trivia: the answer is shown as a tappable quiz. */
    val isQuiz: Boolean = feature == Feature.LEARNING && subtask == "trivia"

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
    /** Every answer card is signed "AI Tutor" (PO: one sender name in all features); Santa AI keeps its own name. */
    private val aiTitle: UiText = UiText.Res(if (feature == Feature.SANTA) R.string.tool_santa_title else R.string.nav_ai_tutor)

    /**
     * Browsing Chat: web-search answers may carry citation numbers like "[1, 5]" with no link
     * behind them; drop them (PO). Only Browsing, so maths like "[1, 2]" elsewhere is untouched.
     */
    private fun clean(text: String): String =
        if (feature == Feature.BROWSING) CITATION.replace(text, "") else text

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

    /**
     * AI Tutor's and Santa's greetings, each with suggestion cards (layout of Figma Santa AI 2183:11841;
     * AI Tutor uses the same layout at the user's request).
     */
    private fun greeting(): List<ChatItem> = when (feature) {
        Feature.AI_TUTOR -> listOf(ChatItem.Welcome(UiText.Res(R.string.chat_hello), fullWidth = true)) +
            List(SUGGESTIONS) { ChatItem.Suggestion(R.array.tutor_suggestions, it) }
        Feature.SANTA -> listOf(ChatItem.Welcome(UiText.Res(R.string.santa_hello), fullWidth = true)) +
            List(SUGGESTIONS) { ChatItem.Suggestion(R.array.santa_suggestions, it) }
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
        firstUserId = firstUser
        val documentName = fileName
        val items = saved.map { m ->
            when (m.role) {
                // Photos stay on the phone; if one is gone (e.g. restored on a new phone) the text still shows.
                Role.USER -> userItem(
                    m.id, m.text, m.imagePath?.takeIf { photoExists(it) },
                    m.fileName ?: documentName.takeIf { m.id == firstUser },
                )
                Role.ASSISTANT -> ChatItem.Ai(m.id, aiTitle, clean(m.text), feedback = m.feedback, quiz = isQuiz)
            }
        }
        _items.value = items.markLast()
        fileName = null
    }

    private suspend fun photoExists(path: String): Boolean = photos.exists(path)

    /** Id of the first question (it carries the mode tag); set when it is saved or loaded. */
    private var firstUserId: Long? = null
    /** "You", filled in by the screen (the ViewModel holds no Context). */
    var youLabel: String = "You"
    /** "Sources", filled in by the screen. */
    var sourcesLabel: String = "Sources"

    private fun userItem(id: Long, text: String, photo: String?, file: String?) =
        ChatItem.User(
            id = id,
            // The student's own card says "You"; Browsing, YouTube and File Upload show the question itself.
            title = when {
                questionAsTitle -> UiText.Plain(text)
                modeLabel != null && id == firstUserId -> UiText.Plain("$youLabel · $modeLabel")
                else -> UiText.Res(R.string.chat_you)
            },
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
            if (firstUserId == null) firstUserId = saved.id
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
        _items.update { (it + ChatItem.Ai(streamingId, aiTitle, "", streaming = true, status = loadingStatus(photo), quiz = isQuiz)).markLast() }
        _busy.value = true

        val question = ChatQuestion(
            featureId = feature.id,
            history = turns,
            subtask = subtask,
            imagePath = photo,
            // Filled in below with only the part of the document this question needs.
            fileText = null,
            youtubeUrl = youtubeUrl,
            targetLanguage = targetLanguage,
            appLanguage = AppLanguages.replyLanguage(),
            options = options,
        )
        streamJob = viewModelScope.launch {
            val answer = StringBuilder()
            var failed: AnswerEvent.Error? = null
            var sources: List<com.autonoumus.ai.aitutormathhelpertimeline.domain.model.AnswerSource> = emptyList()
            // No first words after FIRST_WORDS_MS (blank photo, slow network): stop and offer to try again.
            val watchdog = launch {
                delay(FIRST_WORDS_MS)
                if (answer.isEmpty()) {
                    failed = AnswerEvent.Error(TIMEOUT_CODE, "")
                    streamJob?.cancel()
                }
            }
            try {
                // An attached document (File Upload, or a file added in any AI tool) goes with every
                // question. A big document (a whole book) is not sent whole: a digest for summaries, or
                // the matching pages for a question, chosen on the phone (see DocumentContextRepository).
                val document = fileText
                val asked = if (document == null) {
                    question
                } else {
                    // "Use the attached document" (file only): the whole document / its digest, not a search.
                    val lastQuestion = if (first && documentOnly) "" else turns.lastOrNull { it.role == Role.USER }?.text.orEmpty()
                    question.copy(fileText = documents.contextFor(document, lastQuestion, firstQuestion = first))
                }
                chat.streamAnswer(asked).collect { event ->
                    when (event) {
                        is AnswerEvent.Delta -> {
                            watchdog.cancel()
                            answer.append(event.text)
                            val text = answer.toString()
                            updateAi(streamingId) { it.copy(text = clean(text)) }
                        }
                        is AnswerEvent.Error -> failed = event
                        is AnswerEvent.Sources -> sources = event.items.filter { it.url.startsWith("http") }.take(MAX_SOURCES)
                        else -> Unit
                    }
                }
                watchdog.cancel()
                val error = failed
                if (error != null && answer.isEmpty()) {
                    updateAi(streamingId) { it.copy(text = error.message, streaming = false, error = true) }
                    if (error.isLimitReached) _events.trySend(ChatUiEvent.LimitReached(error.resetAt))
                } else if (answer.trim().length < MIN_ANSWER_CHARS && answer.none { it.isDigit() }) {
                    // A cut-off reply ("It"; a short number like "4" is a real answer): an error with Try again.
                    _events.trySend(ChatUiEvent.ShortAnswer(streamingId))
                } else {
                    // Browsing Chat: the web pages used are listed under the answer as tappable links
                    // (saved with it, so they are still there when the chat is opened from History).
                    if (sources.isNotEmpty()) {
                        answer.append("\n\n**").append(sourcesLabel).append("**\n")
                        sources.forEachIndexed { i, src -> answer.append("${i + 1}. ${src.title.take(80)}\n${src.url}\n") }
                    }
                    val text = clean(answer.toString().trimEnd())
                    val saved = save(Role.ASSISTANT, text)
                    _items.update { list ->
                        list.map { if (it is ChatItem.Ai && it.id == streamingId) it.copy(id = saved.id, text = text, streaming = false) else it }
                            .markLast()
                    }
                }
            } catch (e: CancellationException) {
                // Stopped by the watchdog: show "taking too long" with Try again. Leaving the screen: nothing to show.
                if (failed?.code == TIMEOUT_CODE) _events.trySend(ChatUiEvent.TimedOut(streamingId)) else throw e
            } finally {
                watchdog.cancel()
                _busy.value = false
            }
        }
    }

    /** The screen shows [text] in place of the unfinished answer (taking too long, cut-off reply). */
    fun showAnswerError(id: Long, text: String) {
        updateAi(id) { it.copy(text = text, streaming = false, error = true) }
    }

    /** Try again on a failed answer: drop it and ask the last question again. */
    fun retry(item: ChatItem.Ai) {
        if (_busy.value) return
        _items.update { list -> list.filterNot { it.key == item.key } }
        _busy.value = true
        ask(photo = lastPhoto)
    }

    /** The photo of the latest question, so Try again on a scan sends it again. */
    private val lastPhoto: String?
        get() = (_items.value.lastOrNull { it is ChatItem.User } as? ChatItem.User)?.photoPath

    /** What the loading card says until the first words arrive. */
    private fun loadingStatus(photo: String?): Int = when {
        feature == Feature.SCAN_TRANSLATE -> R.string.chat_status_translating
        feature == Feature.SCAN_MATH -> R.string.chat_status_solving
        photo != null || feature.group == FeatureGroup.SCAN -> R.string.chat_status_reading_image
        feature == Feature.BROWSING -> R.string.chat_status_searching
        fileText != null -> R.string.chat_status_reading_file
        else -> R.string.chat_status_writing
    }

    fun setFeedback(item: ChatItem.Ai, value: Int) {
        updateAi(item.id) { it.copy(feedback = value) }
        if (value != 0) _events.trySend(ChatUiEvent.Toast(R.string.chat_feedback_thanks))
        if (item.id > 0) viewModelScope.launch { history.setFeedback(item.id, value) }
        // Google Play's review card after a finished, liked answer: no question of our own first.
        if (value == 1) askForReviewOnce()
    }

    /** A quick reason after a thumbs-down goes to the team with the tool, question and answer start. */
    fun sendDislikeReason(item: ChatItem.Ai, reason: String) {
        val list = _items.value
        val question = list.subList(0, list.indexOfFirst { it.key == item.key }.coerceAtLeast(0))
            .lastOrNull { it is ChatItem.User } as? ChatItem.User
        val text = "Tool: ${feature.title}${subtask?.let { " ($it)" }.orEmpty()}\nReason: $reason\n\n" +
            "Question: ${question?.text.orEmpty().take(500)}\n\nAnswer: ${item.text.take(800)}"
        viewModelScope.launch {
            runCatching { feedback.send(FeedbackMessage(FeedbackMessage.Kind.SUPPORT, text, title = "Answer feedback: $reason")) }
        }
    }

    private fun askForReviewOnce() {
        viewModelScope.launch {
            if (preferences.reviewAsked.first()) return@launch
            preferences.setReviewAsked()
            _events.send(ChatUiEvent.AskForReview)
        }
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


    /** "Export message": writes the answer to the file the student picked. */
    fun exportAnswer(uri: Uri, text: String) {
        viewModelScope.launch {
            if (exporter.write(uri, text)) _events.send(ChatUiEvent.Toast(R.string.msg_exported))
        }
    }

    /** Header share: the whole chat as clean text (math readable, no Markdown or citation marks). */
    fun shareText(): String = _items.value.joinToString("\n\n") {
        when (it) {
            is ChatItem.User -> "Q: ${MarkdownLite.mathOnly(it.text)}"
            is ChatItem.Ai -> if (it.error) "" else MarkdownLite.plain(it.text)
            is ChatItem.Welcome, is ChatItem.Suggestion -> ""
        }
    }.replace(Regex("\n{3,}"), "\n\n").trim()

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
            // The attached document stays with the chat (on the phone only) for follow-ups.
            val text = fileText
            if (text != null) {
                history.saveDocument(conversationId, AttachedDocument(text, fileName))
            }
        }
        return history.addMessage(conversationId, role, content, photoPath = photo, fileName = file)
    }

    companion object {
        /** " [1]", "[1, 5]", "[2-4]" written after a sentence. */
        private val CITATION = Regex("""[ \u00A0]?\[\d{1,2}(?:\s*[,–-]\s*\d{1,2})*](?!\()""")
        const val ARG_FEATURE = "featureId"
        const val ARG_CONVERSATION = "conversationId"
        const val ARG_SUBTASK = "subtask"
        const val ARG_PROMPT = "prompt"
        const val ARG_IMAGE = "imagePath"
        const val ARG_YOUTUBE = "youtubeUrl"
        const val ARG_TARGET_LANGUAGE = "targetLanguage"
        const val ARG_FILE_NAME = "fileName"
        const val ARG_DOCUMENT_ONLY = "documentOnly"
        const val ARG_MODE_LABEL = "modeLabel"
        /** No first words after this long: "This is taking too long" with Try again. */
        private const val FIRST_WORDS_MS = 45_000L
        /** Shorter replies are treated as cut off. */
        private const val MIN_ANSWER_CHARS = 3
        private const val MAX_SOURCES = 5
        private const val TIMEOUT_CODE = "timeout"

        private const val NO_CONVERSATION = -1L
        /** Earlier turns sent with each question as memory. */
        private const val MEMORY_TURNS = 20
        private const val TITLE_MAX = 80
        /** Items in R.array.santa_suggestions and R.array.tutor_suggestions (same count in every language). */
        private const val SUGGESTIONS = 4
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
