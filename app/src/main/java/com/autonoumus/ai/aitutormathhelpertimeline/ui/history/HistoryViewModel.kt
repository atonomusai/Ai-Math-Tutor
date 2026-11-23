package com.autonoumus.ai.aitutormathhelpertimeline.ui.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.ConversationSummary
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.ConversationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** History (all chats) or Bookmarks (saved chats), filtered by category. */
@HiltViewModel
class HistoryViewModel @Inject constructor(
    state: SavedStateHandle,
    private val conversations: ConversationRepository,
) : ViewModel() {

    val bookmarksOnly: Boolean = state.get<Boolean>("bookmarks") ?: false

    val filter = MutableStateFlow(HistoryFilter.ALL)

    val items: StateFlow<List<ConversationSummary>> =
        combine(conversations.observeSummaries(bookmarksOnly), filter) { list, f ->
            list.filter { f.matches(it.conversation.featureId) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun toggleBookmark(item: ConversationSummary) {
        viewModelScope.launch {
            conversations.setBookmarked(item.conversation.id, !item.conversation.isBookmarked)
        }
    }

    /** Deletes the chat with its photos and document. */
    fun delete(item: ConversationSummary) {
        viewModelScope.launch { conversations.delete(item.conversation.id) }
    }
}
