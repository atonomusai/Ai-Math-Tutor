package com.autonoumus.ai.aitutormathhelpertimeline.ui.purchase

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.autonoumus.ai.aitutormathhelpertimeline.data.billing.Billing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Paywall: the weekly plan from Google Play, purchases and Restore.
 * Billing is a thin wrapper over Play Billing, so no extra repository sits in between.
 */
@HiltViewModel
class PurchaseViewModel @Inject constructor(
    private val billing: Billing,
) : ViewModel() {

    /** Real price and trial availability; null until Google Play answers (demo price shown). */
    val plan: StateFlow<Billing.Plan?> = billing.plan

    private val _restoring = MutableStateFlow(false)
    val restoring: StateFlow<Boolean> = _restoring.asStateFlow()

    private val restoreResults = Channel<Billing.Result>(Channel.BUFFERED)

    /** Results of purchases (from Google Play's sheet) and of Restore. */
    val results: Flow<Billing.Result> = merge(billing.results, restoreResults.receiveAsFlow())

    init {
        viewModelScope.launch { runCatching { billing.loadPlan() } }
    }

    /**
     * Opens Google Play's payment sheet. Runs in the screen's scope because it needs the
     * current Activity; the result arrives on [results].
     */
    suspend fun buy(activity: Activity, withTrial: Boolean): Boolean = billing.buy(activity, withTrial)

    fun restore() {
        if (_restoring.value) return
        _restoring.value = true
        viewModelScope.launch {
            val result = try {
                billing.restore()
            } finally {
                _restoring.value = false
            }
            restoreResults.send(result)
        }
    }
}
