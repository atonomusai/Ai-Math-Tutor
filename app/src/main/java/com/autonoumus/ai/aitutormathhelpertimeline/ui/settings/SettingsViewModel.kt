package com.autonoumus.ai.aitutormathhelpertimeline.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autonoumus.ai.aitutormathhelpertimeline.data.billing.Billing
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.AccountRepository
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.ConversationRepository
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SettingsEvent {
    /** Restore Purchases finished: PRO found or not. */
    data class Restored(val pro: Boolean) : SettingsEvent
    /** Restore Purchases couldn't reach Google Play or the backend. */
    data object NoConnection : SettingsEvent
    data object DataDeleted : SettingsEvent
}

/** Settings: voice, language, Restore Purchases and Delete Your Data. */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferences: UserPreferencesRepository,
    private val conversations: ConversationRepository,
    private val account: AccountRepository,
    private val billing: Billing,
) : ViewModel() {

    /** True while Restore Purchases is checking (the screen shows "Loading..."). */
    private val _restoring = MutableStateFlow(false)
    val restoring: StateFlow<Boolean> = _restoring.asStateFlow()

    private val _events = Channel<SettingsEvent>(Channel.BUFFERED)
    val events: Flow<SettingsEvent> = _events.receiveAsFlow()

    suspend fun currentVoice(): String? = preferences.defaultVoice.first()

    fun setVoice(id: String) {
        viewModelScope.launch { preferences.setDefaultVoice(id) }
    }

    fun setLanguage(code: String) {
        viewModelScope.launch { preferences.setAppLanguage(code) }
    }

    /** Google Play subscriptions on this account are re-checked; without Google Play, asks the backend. */
    fun restorePurchases() {
        if (_restoring.value) return
        _restoring.value = true
        viewModelScope.launch {
            val event = when (billing.restore()) {
                Billing.Result.Pro -> SettingsEvent.Restored(pro = true)
                Billing.Result.NotFound -> SettingsEvent.Restored(pro = false)
                else -> try {
                    SettingsEvent.Restored(account.isPro())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    SettingsEvent.NoConnection
                }
            }
            _restoring.value = false
            _events.send(event)
        }
    }

    /** Every chat, photo, document and cached file. */
    fun deleteAllData() {
        viewModelScope.launch {
            conversations.deleteEverything()
            _events.send(SettingsEvent.DataDeleted)
        }
    }
}
