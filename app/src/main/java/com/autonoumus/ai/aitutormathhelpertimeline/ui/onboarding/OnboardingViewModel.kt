package com.autonoumus.ai.aitutormathhelpertimeline.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val preferences: UserPreferencesRepository,
) : ViewModel() {

    private val _finished = Channel<Unit>(Channel.CONFLATED)
    /** Fires once the "onboarding done" flag is saved; then the paywall opens. */
    val finished: Flow<Unit> = _finished.receiveAsFlow()

    fun finish() {
        viewModelScope.launch {
            preferences.setOnboardingDone(true)
            _finished.send(Unit)
        }
    }
}
