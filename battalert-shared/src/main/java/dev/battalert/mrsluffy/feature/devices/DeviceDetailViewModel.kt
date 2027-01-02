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
package dev.battalert.mrsluffy.feature.devices

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.battalert.mrsluffy.common.stateInWhileSubscribed
import dev.battalert.mrsluffy.domain.model.DeviceSettings
import dev.battalert.mrsluffy.domain.repository.ConnectivityRepository
import dev.battalert.mrsluffy.domain.repository.DeviceRepository
import dev.battalert.mrsluffy.domain.repository.EventHistoryItem
import dev.battalert.mrsluffy.domain.repository.EventRepository
import dev.battalert.mrsluffy.domain.repository.GroupRepository
import dev.battalert.mrsluffy.domain.repository.PeerCheckResult
import dev.battalert.mrsluffy.domain.usecase.DeviceOverview
import dev.battalert.mrsluffy.domain.usecase.ObserveDeviceOverviewsUseCase
import java.time.Clock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

sealed interface ConnectionCheckState {
    data object Idle : ConnectionCheckState
    data object Checking : ConnectionCheckState
    data class Done(val result: PeerCheckResult) : ConnectionCheckState
}

sealed interface DeviceDetailUiState {
    data object Loading : DeviceDetailUiState

    /** Unpaired (here or from another phone) while the screen was open. */
    data object NotFound : DeviceDetailUiState
    data class Content(
        val overview: DeviceOverview,
        val history: List<EventHistoryItem>,
        val deviceNames: Map<String, String>,
        val defaultThreshold: Int,
        val hasPeers: Boolean,
        val nowMs: Long,
    ) : DeviceDetailUiState
}

@HiltViewModel(assistedFactory = DeviceDetailViewModel.Factory::class)
class DeviceDetailViewModel @AssistedInject constructor(
    @Assisted private val deviceId: String,
    observeDevices: ObserveDeviceOverviewsUseCase,
    eventRepository: EventRepository,
    private val deviceRepository: DeviceRepository,
    private val groupRepository: GroupRepository,
    private val connectivity: ConnectivityRepository,
    private val clock: Clock,
) : ViewModel() {

    private val busy = MutableStateFlow(false)

    private val _connectionCheck = MutableStateFlow<ConnectionCheckState>(ConnectionCheckState.Idle)
    val connectionCheck: StateFlow<ConnectionCheckState> = _connectionCheck.asStateFlow()

    val uiState: StateFlow<DeviceDetailUiState> = combine(
        observeDevices(),
        eventRepository.observeForDevice(deviceId, limit = 50),
        groupRepository.observe(),
    ) { devices, history, group ->
        val overview = devices.firstOrNull { it.device.id == deviceId } ?: return@combine DeviceDetailUiState.NotFound
        DeviceDetailUiState.Content(
            overview = overview,
            history = history,
            deviceNames = devices.associate { it.device.id to it.device.name },
            defaultThreshold = group.defaultThreshold,
            hasPeers = devices.any { !it.device.isSelf },
            nowMs = clock.millis(),
        )
    }.stateInWhileSubscribed(viewModelScope, DeviceDetailUiState.Loading)

    /** Pings the phone now; also refreshes its battery and flushes queued alerts if it answers. */
    fun checkConnection() {
        if (_connectionCheck.value == ConnectionCheckState.Checking) return
        _connectionCheck.value = ConnectionCheckState.Checking
        viewModelScope.launch { _connectionCheck.value = ConnectionCheckState.Done(connectivity.checkPeer(deviceId)) }
    }

    fun rename(name: String) = launchGuarded { deviceRepository.rename(deviceId, name) }

    fun makeActive() = launchGuarded { groupRepository.setActiveDevice(deviceId) }

    fun updateSettings(transform: (DeviceSettings) -> DeviceSettings) {
        val current = (uiState.value as? DeviceDetailUiState.Content)?.overview?.device?.settings ?: return
        launchGuarded { deviceRepository.updateSettings(transform(current)) }
    }

    /** Removing this phone means leaving the group; removing a peer unpairs it everywhere. */
    fun remove() = launchGuarded { deviceRepository.removeDevice(deviceId) }

    private fun launchGuarded(block: suspend () -> Unit) {
        viewModelScope.launch {
            busy.value = true
            try {
                block()
            } catch (_: IllegalArgumentException) {
                // Validation errors (e.g. blank name) are prevented by the UI; ignore races.
            } finally {
                busy.value = false
            }
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(deviceId: String): DeviceDetailViewModel
    }
}
