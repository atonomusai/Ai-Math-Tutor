package com.autonoumus.ai.aitutormathhelpertimeline.ui.tools

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ToolsViewModel @Inject constructor(
    private val preferences: UserPreferencesRepository,
) : ViewModel() {

    /** "Meet your AI Tutor" shows until the student closes it once. Hidden until known. */
    val tutorTipVisible: StateFlow<Boolean> = preferences.tutorTipDismissed
        .map { dismissed -> !dismissed }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun dismissTutorTip() {
        viewModelScope.launch { preferences.setTutorTipDismissed() }
    }
}
