package com.autonoumus.ai.aitutormathhelpertimeline.ui.form

import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.DocumentReader
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.PhotoStore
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
    data class PhotoText(val text: String) : ToolFormEvent
    data object NoTextFound : ToolFormEvent
}

/**
 * The tool forms' slow work: reading an attached document and reading the text in a photo
 * (import, crop, rotate, recognise). Everything runs off the main thread in the data layer.
 */
@HiltViewModel
class ToolFormViewModel @Inject constructor(
    private val documents: DocumentReader,
    private val photos: PhotoStore,
    private val recognition: TextRecognitionRepository,
    private val pending: PendingInput,
) : ViewModel() {

    /** The photo on the crop screen; null when that screen is closed. */
    private val _cropPhoto = MutableStateFlow<Bitmap?>(null)
    val cropPhoto: StateFlow<Bitmap?> = _cropPhoto.asStateFlow()

    private val _recognizing = MutableStateFlow(false)
    val recognizing: StateFlow<Boolean> = _recognizing.asStateFlow()

    private val _events = Channel<ToolFormEvent>(Channel.BUFFERED)
    val events: Flow<ToolFormEvent> = _events.receiveAsFlow()

    fun readFile(uri: Uri) {
        viewModelScope.launch {
            val name = documents.displayName(uri)
            val text = documents.read(uri)
            _events.send(if (text == null) ToolFormEvent.FileUnreadable else ToolFormEvent.FileText(name, text))
        }
    }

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
            } finally {
                _recognizing.value = false
            }
            _events.send(if (text.isBlank()) ToolFormEvent.NoTextFound else ToolFormEvent.PhotoText(text))
        }
    }

    /** Parameters other than the target language go to the chat through [PendingInput]. */
    fun prepareChat(options: Map<String, String>) {
        pending.put(options = options.filterKeys { it != TARGET_LANGUAGE })
    }

    companion object {
        const val TARGET_LANGUAGE = "target_language"
    }
}
