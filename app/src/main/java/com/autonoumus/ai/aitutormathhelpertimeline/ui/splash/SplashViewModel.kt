package com.autonoumus.ai.aitutormathhelpertimeline.ui.splash

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Where the splash goes next; null while the splash is still showing. */
enum class SplashNext { TOOLS, GET_STARTED }

@HiltViewModel
class SplashViewModel @Inject constructor(
    private val preferences: UserPreferencesRepository,
) : ViewModel() {

    private val _next = MutableStateFlow<SplashNext?>(null)
    val next: StateFlow<SplashNext?> = _next.asStateFlow()

    init {
        viewModelScope.launch {
            delay(SPLASH_MS)
            // Never wait on anything slow here: no network, no sign-in, no limits. If the saved
            // setting can't be read in time, treat it as a first launch and carry on.
            val done = try {
                withTimeoutOrNull(READ_TIMEOUT_MS) { preferences.onboardingDone.first() } ?: false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Couldn't read onboarding flag", e)
                false
            }
            _next.value = if (done) SplashNext.TOOLS else SplashNext.GET_STARTED
        }
    }

    private companion object {
        const val SPLASH_MS = 1500L
        const val READ_TIMEOUT_MS = 2000L
        const val TAG = "Splash"
    }
}
