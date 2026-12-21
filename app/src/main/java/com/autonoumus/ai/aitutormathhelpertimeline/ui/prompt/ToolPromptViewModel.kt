package com.autonoumus.ai.aitutormathhelpertimeline.ui.prompt

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.book.BookLibrary
import com.autonoumus.ai.aitutormathhelpertimeline.ui.common.PendingInput
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** The document chosen on the File Upload sheet. */
data class AttachedFileState(
    val name: String? = null,
    /** Whole text of a small document, or a reference to a book indexed on the phone. */
    val text: String? = null,
    val reading: Boolean = false,
    val unreadable: Boolean = false,
    val noSpace: Boolean = false,
    val pagesRead: Int = 0,
    val totalPages: Int = 0,
) {
    val ready: Boolean get() = text != null && !reading
}

/**
 * File Upload sheet. Documents of any size (books up to 25,000 pages) are read page by page by
 * [BookLibrary] in the app's scope, so reading continues if the sheet is closed and reopened.
 */
@HiltViewModel
class ToolPromptViewModel @Inject constructor(
    private val library: BookLibrary,
    private val pending: PendingInput,
) : ViewModel() {

    val file: StateFlow<AttachedFileState> = library.state
        .map { AttachedFileState(it.name, it.result, it.reading, it.unreadable, it.noSpace, it.pagesRead, it.totalPages) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AttachedFileState())

    fun readFile(uri: Uri) = library.start(uri)

    fun removeFile() = library.clear()

    /** Hands the document (text or book reference) to the chat screen. */
    fun prepareChat() {
        pending.put(fileText = library.take().result)
    }
}
