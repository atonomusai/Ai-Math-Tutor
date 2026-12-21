package com.autonoumus.ai.aitutormathhelpertimeline.ui.form

import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.book.BookLibrary
import com.autonoumus.ai.aitutormathhelpertimeline.ui.prompt.AttachedFileState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.PhotoStore
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.AdultContentException
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.AccountRepository
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.TextRecognitionRepository
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.PendingInput
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Text that should be added to the question box, or why nothing could be added. */
sealed interface ToolFormEvent {
    data class FileText(val name: String, val text: String) : ToolFormEvent
    data object FileUnreadable : ToolFormEvent
    /** [noisy]: looks like a screenshot of an app (status bar time, button labels), not a question. */
    data class PhotoText(val text: String, val noisy: Boolean = false) : ToolFormEvent
    data object NoTextFound : ToolFormEvent
    /** The photo was refused as adult content. */
    data object AdultContent : ToolFormEvent
}

/**
 * The tool forms' slow work: reading an attached document and reading the text in a photo
 * (import, crop, rotate, recognise). Everything runs off the main thread in the data layer.
 */
@HiltViewModel
class ToolFormViewModel @Inject constructor(
    private val library: BookLibrary,
    private val photos: PhotoStore,
    private val recognition: TextRecognitionRepository,
    private val pending: PendingInput,
    private val account: AccountRepository,
) : ViewModel() {

    /** PRO users may type 5000 characters, free users 1500. Free until the backend says otherwise. */
    private val _pro = MutableStateFlow(false)
    val pro: StateFlow<Boolean> = _pro.asStateFlow()


    /** The photo on the crop screen; null when that screen is closed. */
    private val _cropPhoto = MutableStateFlow<Bitmap?>(null)
    val cropPhoto: StateFlow<Bitmap?> = _cropPhoto.asStateFlow()

    private val _recognizing = MutableStateFlow(false)
    val recognizing: StateFlow<Boolean> = _recognizing.asStateFlow()

    private val _events = Channel<ToolFormEvent>(Channel.BUFFERED)
    val events: Flow<ToolFormEvent> = _events.receiveAsFlow()

    /**
     * The attached document (any size, read page by page on the phone like File Upload). It goes to
     * the chat as a document, not into the text box, so books and long files work.
     */
    val file: StateFlow<AttachedFileState> = library.state
        .map { AttachedFileState(it.name, it.result, it.reading, it.unreadable, it.noSpace, it.pagesRead, it.totalPages) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AttachedFileState())

    private var fileTaken = false

    init {
        // Start empty: a file left on the File Upload sheet is not this form's file.
        if (!library.state.value.reading) library.clear()
        viewModelScope.launch { _pro.value = runCatching { account.isPro() }.getOrDefault(false) }
    }

    fun readFile(uri: Uri) {
        fileTaken = false
        library.start(uri)
    }

    fun removeFile() = library.clear()

    /** A photo was taken or picked: shrink it and open the crop screen. */
    fun photoChosen(uri: Uri) {
        viewModelScope.launch {
            val bitmap = photos.importPhoto(uri)?.let { photos.load(it) }
            if (bitmap == null) _events.send(ToolFormEvent.NoTextFound) else _cropPhoto.value = bitmap
        }
    }

    fun rotateCrop() {
        val bitmap = _cropPhoto.value ?: return
        viewModelScope.launch { _cropPhoto.value = photos.turned(bitmap) }
    }

    fun cancelCrop() {
        _cropPhoto.value = null
    }

    /** Keeps [area] of the photo (see CropImageView.cropArea) and reads its text. */
    fun useCrop(area: Rect?) {
        val bitmap = _cropPhoto.value ?: return
        _cropPhoto.value = null
        _recognizing.value = true
        viewModelScope.launch {
            val text = try {
                runCatching { photos.saveCrop(bitmap, area) }.getOrNull()
                    ?.let { recognition.readAnywhere(it) }
                    .orEmpty()
            } catch (_: AdultContentException) {
                _events.send(ToolFormEvent.AdultContent)
                return@launch
            } finally {
                _recognizing.value = false
            }
            _events.send(if (text.isBlank()) ToolFormEvent.NoTextFound else ToolFormEvent.PhotoText(text, looksLikeScreenshot(text)))
        }
    }

    /** Parameters other than the target language go to the chat through [PendingInput]. */
    fun prepareChat(options: Map<String, String>) {
        val document = if (file.value.ready) library.take().result.also { fileTaken = true } else null
        pending.put(fileText = document, options = options.filterKeys { it != TARGET_LANGUAGE })
    }

    override fun onCleared() {
        // Left the form without generating: forget the file (File Upload starts empty too).
        if (!fileTaken) library.clear()
        super.onCleared()
    }

    companion object {
        const val TARGET_LANGUAGE = "target_language"

        private val STATUS_TIME = Regex("""^\s*\d{1,2}:\d{2}\b""")
        private val SPACES = Regex("""\s+""")
        private val UI_WORDS = listOf("write here", "generate", "advance", "parameters", "add file", "topic:", "question:")

        /**
         * True when OCR text reads like an app screen rather than a question: a status-bar time on
         * the first line, app labels ("Write here", "Generate"), or mostly one- or two-word lines.
         */
        fun looksLikeScreenshot(text: String): Boolean {
            val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) return false
            val lower = text.lowercase()
            val uiHits = UI_WORDS.count { it in lower }
            val shortLines = lines.count { it.split(SPACES).size <= 2 }
            return STATUS_TIME.containsMatchIn(lines.first()) || uiHits >= 2 ||
                (lines.size >= 4 && shortLines * 3 >= lines.size * 2)
        }
    }
}
