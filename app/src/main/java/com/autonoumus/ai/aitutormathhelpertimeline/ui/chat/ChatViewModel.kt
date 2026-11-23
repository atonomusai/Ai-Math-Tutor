package com.autonoumus.ai.aitutormathhelpertimeline.ui.chat

import android.app.Application
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.core.database.dao.ConversationDao
import com.autonoumus.ai.aitutormathhelpertimeline.core.database.dao.MessageDao
import com.autonoumus.ai.aitutormathhelpertimeline.core.database.entity.ConversationEntity
import com.autonoumus.ai.aitutormathhelpertimeline.core.database.entity.MessageEntity
import com.autonoumus.ai.aitutormathhelpertimeline.core.model.Feature
import com.autonoumus.ai.aitutormathhelpertimeline.core.model.FeatureGroup
import com.autonoumus.ai.aitutormathhelpertimeline.ui.prompt.ToolPromptSheet
import com.autonoumus.ai.aitutormathhelpertimeline.core.util.AppLanguages
import com.autonoumus.ai.aitutormathhelpertimeline.core.network.AiChatClient
import com.autonoumus.ai.aitutormathhelpertimeline.core.network.ChatEvent
import com.autonoumus.ai.aitutormathhelpertimeline.core.network.ChatMessageDto
import com.autonoumus.ai.aitutormathhelpertimeline.core.network.ChatRequest
import com.autonoumus.ai.aitutormathhelpertimeline.core.network.ImageDto
import com.autonoumus.ai.aitutormathhelpertimeline.core.network.PendingInput
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** One-off things the screen should do. */
sealed interface ChatUiEvent {
    data class Toast(val textRes: Int) : ChatUiEvent
    data class LimitReached(val resetAt: String?) : ChatUiEvent
}

/**
 * Runs one conversation: sends questions to the backend, streams the answer into the list,
 * and saves both on the phone (Room). Arguments come from the navigation bundle:
 * featureId, conversationId, subtask, prompt, imagePath, youtubeUrl, targetLanguage.
 */
@HiltViewModel
class ChatViewModel @Inject constructor(
    app: Application,
    private val state: SavedStateHandle,
    private val client: AiChatClient,
    private val conversations: ConversationDao,
    private val messages: MessageDao,
    pending: PendingInput,
) : AndroidViewModel(app) {

    val feature: Feature = Feature.fromId(state.get<String>("featureId").orEmpty()) ?: Feature.AI_TUTOR
    private val subtask: String? = state.get<String>("subtask")
    private var youtubeUrl: String? = state.get<String>("youtubeUrl")
    private val targetLanguage: String? = state.get<String>("targetLanguage")
    private val pendingInput = pending.take()
    private var fileText: String? = pendingInput.first
    private val options: Map<String, String>? = pendingInput.second
    private var photoPath: String? = state.get<String>("imagePath")
    /** Attached document's name, shown on the first question (File Upload). */
    private var fileName: String? = state.get<String>("fileName")
    private val docsDir = File(app.filesDir, "documents")
    private val imagesDir = File(app.filesDir, CHAT_IMAGES_DIR)

    private val _items = MutableStateFlow<List<ChatItem>>(emptyList())
    val items: StateFlow<List<ChatItem>> = _items

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private val _bookmarked = MutableStateFlow(false)
    val bookmarked: StateFlow<Boolean> = _bookmarked

    private val _events = MutableSharedFlow<ChatUiEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<ChatUiEvent> = _events

    private var conversationId: Long = state.get<Long>("conversationId") ?: -1L
    private var streamJob: Job? = null
    private var tempId = -1L

    private val userTitle = feature.title

    /** Browsing, YouTube and File Upload show the question itself as the card title (Figma). */
    private val questionAsTitle = feature == Feature.BROWSING || feature == Feature.YOUTUBE || feature == Feature.FILE_UPLOAD
    private val aiTitle = app.getString(
        when (feature) {
            Feature.AI_TUTOR -> R.string.nav_ai_tutor
            Feature.SCAN_TRANSLATE -> R.string.chat_answer_title_translate
            Feature.BROWSING, Feature.YOUTUBE, Feature.FILE_UPLOAD -> R.string.chat_answer_title_reply
            Feature.SANTA -> R.string.tool_santa_title
            else -> R.string.chat_answer_title_default
        },
    ).let { if (feature.group == FeatureGroup.SCAN && feature != Feature.SCAN_TRANSLATE || feature.group == FeatureGroup.AI_TOOLS) feature.title else it }

    init {
        viewModelScope.launch {
            if (conversationId > 0) {
                loadSaved()
            } else {
                _items.value = greeting(app)
                val prompt = state.get<String>("prompt")
                if (!prompt.isNullOrBlank() || photoPath != null || fileText != null || youtubeUrl != null) {
                    send(prompt.orEmpty())
                }
            }
        }
    }

    /** AI Tutor's hello, or Santa's greeting with suggestions (Figma 2183:11841). */
    private fun greeting(app: Application): List<ChatItem> = when (feature) {
        Feature.AI_TUTOR -> listOf(ChatItem.Welcome(app.getString(R.string.chat_hello)))
        Feature.SANTA -> listOf(ChatItem.Welcome(app.getString(R.string.santa_hello), fullWidth = true)) +
            app.resources.getStringArray(R.array.santa_suggestions).map { ChatItem.Suggestion(it) }
        else -> emptyList()
    }

    private suspend fun loadSaved() {
        val conversation = conversations.getById(conversationId) ?: return
        _bookmarked.value = conversation.isBookmarked
        val saved = messages.recent(conversationId, 500)
        // The document and link stay with the chat so follow-up questions still work.
        withContext(Dispatchers.IO) {
            File(docsDir, "$conversationId.txt").takeIf { it.exists() }?.let { fileText = it.readText() }
            File(docsDir, "$conversationId.name").takeIf { it.exists() }?.let { fileName = it.readText() }
        }
        if (youtubeUrl == null && feature == Feature.YOUTUBE) {
            youtubeUrl = saved.firstNotNullOfOrNull { m -> ToolPromptSheet.normalizeYoutube(m.content).takeIf { m.role == "user" } }
        }
        val firstUser = saved.firstOrNull { it.role == "user" }?.id
        _items.value = saved.map { m ->
            if (m.role == "user") {
                // Photos stay on the phone; if one was removed (e.g. restored on a new phone) the text still shows.
                val photo = m.imagePath?.takeIf { File(it).exists() }
                userItem(m.id, m.content, photo, m.fileName ?: fileName.takeIf { m.id == firstUser })
            } else {
                ChatItem.Ai(m.id, aiTitle, m.content, feedback = m.feedback)
            }
        }.markLast()
        fileName = null
    }

    private fun userItem(id: Long, text: String, photo: String?, file: String?) =
        ChatItem.User(
            id, if (questionAsTitle) text else userTitle, text, photo, file, questionAsTitle,
            bubble = feature == Feature.AI_TUTOR || feature == Feature.SANTA,
        )

    /** Sends a question (also used for the first question that opens the screen). */
    fun send(text: String) {
        if (_busy.value) return
        val question = text.trim()
        val photo = photoPath
        if (question.isEmpty() && photo == null && fileText == null && youtubeUrl == null) return
        // YouTube Summary: a link typed in the chat becomes the video to talk about.
        if (feature == Feature.YOUTUBE) ToolPromptSheet.normalizeYoutube(question)?.let { youtubeUrl = it }
        if (feature == Feature.YOUTUBE && youtubeUrl == null) {
            _events.tryEmit(ChatUiEvent.Toast(R.string.prompt_youtube_invalid))
            return
        }
        val file = fileName

        viewModelScope.launch {
            val shown = question.ifEmpty { youtubeUrl.orEmpty() }
            val id = save("user", shown, questionTitle = file ?: question, photo = photo, file = file)
            val keptPhoto = withContext(Dispatchers.IO) { messages.getById(id)?.imagePath } ?: photo
            _items.value = (_items.value.filterNot { it is ChatItem.Suggestion } + userItem(id, shown, keptPhoto, file)).markLast()
            fileName = null
            ask(photo)
            photoPath = null
        }
    }

    /** Answers the last question again. */
    fun regenerate(item: ChatItem.Ai) {
        if (_busy.value) return
        viewModelScope.launch {
            if (item.id > 0) withContext(Dispatchers.IO) { messages.delete(item.id) }
            _items.value = _items.value.filterNot { it.key == item.key }
            ask(photo = null)
        }
    }

    private fun ask(photo: String?) {
        val history = _items.value.mapNotNull {
            when (it) {
                is ChatItem.User -> ChatMessageDto("user", it.text)
                is ChatItem.Ai -> if (!it.error && it.text.isNotEmpty()) ChatMessageDto("assistant", it.text) else null
                is ChatItem.Welcome, is ChatItem.Suggestion -> null
            }
        }.takeLast(20)
        val first = history.count { it.role == "user" } <= 1

        val streamingId = tempId--
        _items.value = (_items.value + ChatItem.Ai(streamingId, aiTitle, "", streaming = true)).markLast()
        _busy.value = true

        streamJob = viewModelScope.launch {
            val request = ChatRequest(
                feature = feature.id,
                messages = history,
                subtask = subtask,
                image = photo?.let { encodePhoto(it) },
                // File Upload needs the document on every question; other tools only on the first.
                fileText = if (first || feature == Feature.FILE_UPLOAD) fileText else null,
                youtubeUrl = youtubeUrl,
                targetLanguage = targetLanguage,
                appLanguage = AppLanguages.replyLanguage(),
                options = options,
            )
            val answer = StringBuilder()
            var failed: ChatEvent.Error? = null
            client.chat(request).collect { event ->
                when (event) {
                    is ChatEvent.Delta -> {
                        answer.append(event.text)
                        update(streamingId) { it.copy(text = answer.toString()) }
                    }
                    is ChatEvent.Error -> failed = event
                    else -> Unit
                }
            }
            val error = failed
            if (error != null && answer.isEmpty()) {
                update(streamingId) { it.copy(text = error.message, streaming = false, error = true) }
                if (error.code == "limit_reached") _events.tryEmit(ChatUiEvent.LimitReached(error.resetAt))
            } else {
                val savedId = save("assistant", answer.toString())
                _items.value = _items.value.map {
                    if (it is ChatItem.Ai && it.id == streamingId) it.copy(id = savedId, streaming = false) else it
                }.markLast()
            }
            _busy.value = false
        }
    }

    fun setFeedback(item: ChatItem.Ai, value: Int) {
        update(item.id) { it.copy(feedback = value) }
        if (value != 0) _events.tryEmit(ChatUiEvent.Toast(R.string.chat_feedback_thanks))
        if (item.id > 0) viewModelScope.launch(Dispatchers.IO) { messages.setFeedback(item.id, value) }
    }

    fun toggleBookmark() {
        viewModelScope.launch {
            if (conversationId <= 0) return@launch
            val now = !_bookmarked.value
            withContext(Dispatchers.IO) { conversations.setBookmarked(conversationId, now) }
            _bookmarked.value = now
            _events.tryEmit(ChatUiEvent.Toast(if (now) R.string.chat_saved else R.string.chat_unsaved))
        }
    }

    fun attachPhoto(path: String) {
        photoPath = path
    }

    fun shareText(): String = _items.value.joinToString("\n\n") {
        when (it) {
            is ChatItem.User -> "Q: ${it.text}"
            is ChatItem.Ai -> it.text
            is ChatItem.Welcome, is ChatItem.Suggestion -> ""
        }
    }.trim()

    override fun onCleared() {
        streamJob?.cancel()
    }

    // --- helpers ---

    private fun update(id: Long, change: (ChatItem.Ai) -> ChatItem.Ai) {
        _items.value = _items.value.map { if (it is ChatItem.Ai && it.id == id) change(it) else it }
    }

    private fun List<ChatItem>.markLast(): List<ChatItem> {
        val lastAi = indexOfLast { it is ChatItem.Ai }
        return mapIndexed { i, item -> if (item is ChatItem.Ai) item.copy(isLast = i == lastAi) else item }
    }

    /** Saves a message, creating the conversation on the first one. Returns the message id. */
    private suspend fun save(
        role: String,
        content: String,
        questionTitle: String = "",
        photo: String? = null,
        file: String? = null,
    ): Long =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            if (conversationId <= 0) {
                val title = questionTitle.ifBlank { feature.title }.take(80)
                conversationId = conversations.insert(
                    ConversationEntity(featureId = feature.id, subtaskId = subtask, title = title, createdAt = now, updatedAt = now),
                )
                state["conversationId"] = conversationId
                saveDocument()
            } else {
                conversations.getById(conversationId)?.let { conversations.update(it.copy(updatedAt = now)) }
            }
            val kept = photo?.let { keepPhoto(it, now) }
            messages.insert(
                MessageEntity(
                    conversationId = conversationId, role = role, content = content, createdAt = now,
                    imagePath = kept, fileName = file,
                ),
            )
        }

    /**
     * Photos arrive in the cache folder, which Android may empty. A copy goes to
     * files/chat_images/<chat id>/ so the photo is still there when the chat is opened from History.
     */
    private fun keepPhoto(path: String, now: Long): String? = runCatching {
        val dir = File(imagesDir, conversationId.toString()).apply { mkdirs() }
        val target = File(dir, "$now.jpg")
        File(path).copyTo(target, overwrite = true)
        target.absolutePath
    }.getOrNull()

    /** Keeps the document's text with the chat (on the phone only) for follow-ups and History. */
    private fun saveDocument() {
        val text = fileText ?: return
        if (feature != Feature.FILE_UPLOAD) return
        runCatching {
            docsDir.mkdirs()
            File(docsDir, "$conversationId.txt").writeText(text)
            fileName?.let { File(docsDir, "$conversationId.name").writeText(it) }
        }
    }

    private suspend fun encodePhoto(path: String): ImageDto? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = File(path).readBytes()
            ImageDto("image/jpeg", Base64.encodeToString(bytes, Base64.NO_WRAP))
        }.getOrNull()
    }

    companion object {
        /** Folder (inside filesDir) with the photos sent in each chat, one sub-folder per chat id. */
        const val CHAT_IMAGES_DIR = "chat_images"
    }
}
