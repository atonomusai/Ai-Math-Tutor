package com.autonoumus.ai.aitutormathhelpertimeline.ui.listen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ListenViewModel @Inject constructor(
    preferences: UserPreferencesRepository,
) : ViewModel() {
    /** The voice chosen in Settings; read with `.value` when Play is pressed. */
    val voiceId: StateFlow<String?> = preferences.defaultVoice
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
}
