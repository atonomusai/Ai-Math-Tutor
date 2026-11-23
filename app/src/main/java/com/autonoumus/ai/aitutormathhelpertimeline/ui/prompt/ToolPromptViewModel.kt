package com.autonoumus.ai.aitutormathhelpertimeline.ui.prompt

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.DocumentReader
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.PendingInput
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The document chosen on the File Upload sheet. */
data class AttachedFileState(
    val name: String? = null,
    val text: String? = null,
    val reading: Boolean = false,
    val unreadable: Boolean = false,
) {
    val ready: Boolean get() = text != null && !reading
}

@HiltViewModel
class ToolPromptViewModel @Inject constructor(
    private val documents: DocumentReader,
    private val pending: PendingInput,
) : ViewModel() {

    private val _file = MutableStateFlow(AttachedFileState())
    val file: StateFlow<AttachedFileState> = _file.asStateFlow()

    private var readJob: Job? = null

    fun readFile(uri: Uri) {
        readJob?.cancel()
        _file.value = AttachedFileState(reading = true)
        readJob = viewModelScope.launch {
            val name = documents.displayName(uri)
            _file.update { it.copy(name = name) }
            val text = documents.read(uri)
            _file.value = if (text == null) AttachedFileState(unreadable = true) else AttachedFileState(name = name, text = text)
        }
    }

    fun removeFile() {
        readJob?.cancel()
        _file.value = AttachedFileState()
    }

    /** Hands the document's text to the chat screen. */
    fun prepareChat() {
        pending.put(fileText = _file.value.text)
    }
}
