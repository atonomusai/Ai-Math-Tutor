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
import java.util.Locale
import javax.inject.Inject

/** One-off things the screen should do. */
sealed interface ChatUiEvent {
    data class Toast(val textRes: Int) : ChatUiEvent
    data object OpenPurchase : ChatUiEvent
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
    private val youtubeUrl: String? = state.get<String>("youtubeUrl")
    private val targetLanguage: String? = state.get<String>("targetLanguage")
    private val pendingInput = pending.take()
    private var fileText: String? = pendingInput.first
    private val options: Map<String, String>? = pendingInput.second
    private var photoPath: String? = state.get<String>("imagePath")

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
    private val aiTitle = app.getString(
        when (feature) {
            Feature.AI_TUTOR -> R.string.nav_ai_tutor
            Feature.SCAN_TRANSLATE -> R.string.chat_answer_title_translate
            else -> R.string.chat_answer_title_default
        },
    ).let { if (feature != Feature.AI_TUTOR && feature != Feature.SCAN_TRANSLATE) feature.title else it }

    init {
        viewModelScope.launch {
            if (conversationId > 0) {
                loadSaved()
            } else {
                if (feature == Feature.AI_TUTOR) {
                    _items.value = listOf(ChatItem.Welcome(app.getString(R.string.chat_hello)))
                }
                val prompt = state.get<String>("prompt")
                if (!prompt.isNullOrBlank() || photoPath != null || fileText != null || youtubeUrl != null) {
                    send(prompt.orEmpty())
                }
            }
        }
    }

    private suspend fun loadSaved() {
        val conversation = conversations.getById(conversationId) ?: return
        _bookmarked.value = conversation.isBookmarked
        val saved = messages.recent(conversationId, 500)
        _items.value = saved.map { m ->
            if (m.role == "user") ChatItem.User(m.id, userTitle, m.content)
            else ChatItem.Ai(m.id, aiTitle, m.content, feedback = m.feedback)
        }.markLast()
    }

    /** Sends a question (also used for the first question that opens the screen). */
    fun send(text: String) {
        if (_busy.value) return
        val question = text.trim()
        val photo = photoPath
        if (question.isEmpty() && photo == null && fileText == null && youtubeUrl == null) return

        viewModelScope.launch {
            val id = save("user", question.ifEmpty { youtubeUrl.orEmpty() }, questionTitle = question)
            _items.value = (_items.value + ChatItem.User(id, userTitle, question.ifEmpty { youtubeUrl.orEmpty() }, photo)).markLast()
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
                is ChatItem.Welcome -> null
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
                fileText = if (first) fileText else null,
                youtubeUrl = youtubeUrl,
                targetLanguage = targetLanguage,
                appLanguage = Locale.getDefault().getDisplayLanguage(Locale.ENGLISH),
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
                if (error.code == "limit_reached") _events.tryEmit(ChatUiEvent.OpenPurchase)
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
            is ChatItem.Welcome -> ""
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
    private suspend fun save(role: String, content: String, questionTitle: String = ""): Long =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            if (conversationId <= 0) {
                val title = questionTitle.ifBlank { feature.title }.take(80)
                conversationId = conversations.insert(
                    ConversationEntity(featureId = feature.id, subtaskId = subtask, title = title, createdAt = now, updatedAt = now),
                )
                state["conversationId"] = conversationId
            } else {
                conversations.getById(conversationId)?.let { conversations.update(it.copy(updatedAt = now)) }
            }
            messages.insert(MessageEntity(conversationId = conversationId, role = role, content = content, createdAt = now))
        }

    private suspend fun encodePhoto(path: String): ImageDto? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = File(path).readBytes()
            ImageDto("image/jpeg", Base64.encodeToString(bytes, Base64.NO_WRAP))
        }.getOrNull()
    }
}
