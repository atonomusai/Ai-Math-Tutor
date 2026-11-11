package com.autonoumus.ai.aitutormathhelpertimeline.ui.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autonoumus.ai.aitutormathhelpertimeline.core.database.dao.ConversationDao
import com.autonoumus.ai.aitutormathhelpertimeline.core.database.dao.ConversationPreview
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
    private val conversations: ConversationDao,
) : ViewModel() {

    val bookmarksOnly: Boolean = state.get<Boolean>("bookmarks") ?: false
    val filter = MutableStateFlow(HistoryFilter.ALL)

    val items: StateFlow<List<ConversationPreview>> =
        combine(conversations.observePreviews(bookmarksOnly), filter) { list, f ->
            list.filter { f.matches(it.conversation.featureId) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun toggleBookmark(item: ConversationPreview) = viewModelScope.launch {
        conversations.setBookmarked(item.conversation.id, !item.conversation.isBookmarked)
    }

    fun delete(item: ConversationPreview) = viewModelScope.launch {
        conversations.delete(item.conversation.id)
    }
}
