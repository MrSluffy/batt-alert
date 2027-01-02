/*
 * Copyright 2026 John Andrew Camu
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package dev.battalert.mrsluffy.feature.pairing

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.battalert.mrsluffy.common.stateInWhileSubscribed
import dev.battalert.mrsluffy.common.tickerFlow
import dev.battalert.mrsluffy.domain.repository.ConnectivityRepository
import dev.battalert.mrsluffy.domain.repository.InvitationResult
import dev.battalert.mrsluffy.domain.repository.PairingFailure
import dev.battalert.mrsluffy.domain.repository.PairingRepository
import dev.battalert.mrsluffy.domain.repository.PairingResult
import dev.battalert.mrsluffy.domain.repository.PairingUnavailableReason
import java.time.Clock
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PairingTab { SHOW, SCAN }

sealed interface ShowCodeState {
    data object Loading : ShowCodeState
    data class Ready(val payload: String, val expiresAt: Instant) : ShowCodeState
    data class Unavailable(val reason: PairingUnavailableReason) : ShowCodeState
}

sealed interface ScanState {
    data object Scanning : ScanState
    data object Connecting : ScanState
    data class Success(val deviceName: String) : ScanState
    data class Failed(val reason: PairingFailure) : ScanState
}

data class PairingUiState(
    val tab: PairingTab,
    val show: ShowCodeState,
    val scan: ScanState,
    /** Set on the inviting phone when another phone paired with it. */
    val pairedWith: String?,
    val nowMs: Long,
)

@HiltViewModel
class PairingViewModel @Inject constructor(
    private val pairing: PairingRepository,
    private val connectivity: ConnectivityRepository,
    private val savedState: SavedStateHandle,
    private val clock: Clock,
) : ViewModel() {

    private val tab = MutableStateFlow(savedState.get<String>(KEY_TAB)?.let(PairingTab::valueOf) ?: PairingTab.SHOW)
    private val show = MutableStateFlow<ShowCodeState>(ShowCodeState.Loading)
    private val scan = MutableStateFlow<ScanState>(ScanState.Scanning)
    private val pairedWith = MutableStateFlow<String?>(null)

    /** One-second ticker for the expiry countdown, only while the screen is visible. */
    private val ticker = tickerFlow(1_000).map { clock.millis() }

    val uiState: StateFlow<PairingUiState> = combine(tab, show, scan, pairedWith, ticker) { t, s, sc, p, now ->
        PairingUiState(t, s, sc, p, now)
    }.stateInWhileSubscribed(
        viewModelScope,
        PairingUiState(tab.value, ShowCodeState.Loading, ScanState.Scanning, null, clock.millis()),
    )

    init {
        viewModelScope.launch { pairing.pairedEvents.collect { pairedWith.value = it.deviceName } }
        connectivity.requestDiscovery()
        if (tab.value == PairingTab.SHOW) generateCode()
    }

    fun selectTab(value: PairingTab) {
        tab.value = value
        savedState[KEY_TAB] = value.name
        when (value) {
            PairingTab.SHOW -> if (show.value !is ShowCodeState.Ready) generateCode()

            PairingTab.SCAN -> {
                pairing.cancelInvitation() // a phone scanning a code is not also inviting
                show.value = ShowCodeState.Loading
            }
        }
    }

    fun generateCode() {
        show.value = ShowCodeState.Loading
        viewModelScope.launch {
            show.value = when (val r = pairing.createInvitation()) {
                is InvitationResult.Ready -> ShowCodeState.Ready(r.qrPayload, r.expiresAt)
                is InvitationResult.Unavailable -> ShowCodeState.Unavailable(r.reason)
            }
        }
    }

    fun onCodeExpired() {
        if ((show.value as? ShowCodeState.Ready)?.expiresAt?.toEpochMilli()?.let { it <= clock.millis() } == true) generateCode()
    }

    fun onCodeScanned(text: String) {
        if (scan.value != ScanState.Scanning) return
        scan.value = ScanState.Connecting
        viewModelScope.launch {
            scan.value = when (val r = pairing.acceptInvitation(text)) {
                is PairingResult.Success -> ScanState.Success(r.deviceName)
                is PairingResult.Failure -> ScanState.Failed(r.reason)
            }
        }
    }

    fun resetScan() = scan.update { ScanState.Scanning }

    override fun onCleared() {
        pairing.cancelInvitation()
    }

    private companion object {
        const val KEY_TAB = "tab"
    }
}
