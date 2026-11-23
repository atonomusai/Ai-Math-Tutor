package com.autonoumus.ai.aitutormathhelpertimeline.ui.settings

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.FeedbackMessage
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.SendResult
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.FeedbackRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Request Feature, or a support message from E-mail Support (argument mode = "support"). */
@HiltViewModel
class RequestFeatureViewModel @Inject constructor(
    state: SavedStateHandle,
    private val feedback: FeedbackRepository,
) : ViewModel() {

    val isSupport: Boolean = state.get<String>("mode") == "support"

    private val _sending = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = _sending.asStateFlow()

    private val _results = Channel<SendResult>(Channel.BUFFERED)
    val results: Flow<SendResult> = _results.receiveAsFlow()

    fun submit(text: String, title: String, contact: String) {
        val body = text.trim()
        if (body.isEmpty() || _sending.value) return
        _sending.value = true
        viewModelScope.launch {
            val result = feedback.send(
                FeedbackMessage(
                    kind = if (isSupport) FeedbackMessage.Kind.SUPPORT else FeedbackMessage.Kind.FEATURE,
                    text = body,
                    title = title.trim().ifEmpty { null },
                    contact = contact.trim().ifEmpty { null }.takeIf { isSupport },
                ),
            )
            _sending.value = false
            _results.send(result)
        }
    }
}
