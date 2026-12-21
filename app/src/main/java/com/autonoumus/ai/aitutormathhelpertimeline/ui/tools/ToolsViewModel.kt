package com.autonoumus.ai.aitutormathhelpertimeline.ui.tools

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.AccountRepository
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ToolsViewModel @Inject constructor(
    private val preferences: UserPreferencesRepository,
    private val account: AccountRepository,
) : ViewModel() {

    /** "Meet your AI Tutor" shows until the student closes it once. Hidden until known. */
    val tutorTipVisible: StateFlow<Boolean> = preferences.tutorTipDismissed
        .map { dismissed -> !dismissed }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _limitNotice = Channel<String>(Channel.CONFLATED)

    /**
     * Reset time, sent when a free user opens the app with today's questions already used
     * (also after deleting and installing the app again: the backend counts per phone).
     */
    val limitNotice: Flow<String> = _limitNotice.receiveAsFlow()

    init {
        if (!limitNoticeShown) {
            viewModelScope.launch {
                try {
                    val usage = account.todayUsage()
                    if (usage.limitReached && !limitNoticeShown) {
                        limitNoticeShown = true
                        _limitNotice.send(usage.resetAt)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Offline: the limit dialog still appears when a question is sent.
                }
            }
        }
    }

    fun dismissTutorTip() {
        viewModelScope.launch { preferences.setTutorTipDismissed() }
    }

    private companion object {
        /** Once per app launch, not every time the student comes back to this screen. */
        @Volatile var limitNoticeShown = false
    }
}
