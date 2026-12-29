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
package dev.battalert.mrsluffy.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.battalert.mrsluffy.common.stateInWhileSubscribed
import dev.battalert.mrsluffy.data.local.prefs.LocalPreferences
import dev.battalert.mrsluffy.domain.model.Device
import dev.battalert.mrsluffy.domain.repository.ConnectivityRepository
import dev.battalert.mrsluffy.domain.repository.EventHistoryItem
import dev.battalert.mrsluffy.domain.repository.EventRepository
import dev.battalert.mrsluffy.domain.repository.GroupRepository
import dev.battalert.mrsluffy.domain.usecase.DeviceOverview
import dev.battalert.mrsluffy.domain.usecase.ObserveDeviceOverviewsUseCase
import dev.battalert.mrsluffy.platform.permission.PermissionSnapshot
import dev.battalert.mrsluffy.platform.permission.PermissionStatusProvider
import dev.battalert.mrsluffy.service.BackgroundServiceController
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class SetupState(
    val needsNotificationPermission: Boolean = false,
    val alertChannelsBlocked: Boolean = false,
    val needsLocalNetworkPermission: Boolean = false,
    val backgroundServiceDisabled: Boolean = false,
) {
    val complete: Boolean
        get() = !needsNotificationPermission && !alertChannelsBlocked && !needsLocalNetworkPermission && !backgroundServiceDisabled
}

sealed interface DashboardUiState {
    data object Loading : DashboardUiState
    data class Content(
        val devices: List<DeviceOverview>,
        val activeDevice: Device?,
        val recent: List<EventHistoryItem>,
        val deviceNames: Map<String, String>,
        val pendingDeliveries: Int,
        val setup: SetupState,
        val nowMs: Long,
    ) : DashboardUiState {
        val hasPeers: Boolean get() = devices.any { !it.device.isSelf }
    }
}

@HiltViewModel
class DashboardViewModel @Inject constructor(
    observeDevices: ObserveDeviceOverviewsUseCase,
    eventRepository: EventRepository,
    private val groupRepository: GroupRepository,
    private val connectivity: ConnectivityRepository,
    private val permissions: PermissionStatusProvider,
    private val serviceController: BackgroundServiceController,
    prefs: LocalPreferences,
    private val clock: Clock,
) : ViewModel() {

    private val permissionState = MutableStateFlow(permissions.snapshot())

    private val _isRefreshing = MutableStateFlow(false)

    /** True while a user-initiated connection check is running (pull-to-refresh). */
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()
    private var lastAutoCheckMs = 0L

    val uiState: StateFlow<DashboardUiState> = combine(
        observeDevices(),
        eventRepository.observeRecent(limit = RECENT_LIMIT),
        eventRepository.observePendingDeliveries(),
        permissionState,
        prefs.settings,
    ) { devices, recent, pending, perms, local ->
        DashboardUiState.Content(
            devices = devices,
            activeDevice = devices.firstOrNull { it.device.isActive }?.device,
            recent = recent,
            deviceNames = devices.associate { it.device.id to it.device.name },
            pendingDeliveries = pending,
            setup = setupOf(perms, local.backgroundServiceEnabled),
            nowMs = clock.millis(),
        ) as DashboardUiState
    }.stateInWhileSubscribed(viewModelScope, DashboardUiState.Loading)

    /** Called on resume: permissions can change in system settings while we are in the background. */
    fun refreshPermissions() {
        permissionState.value = permissions.snapshot()
        connectivity.requestDiscovery()
    }

    /**
     * Screen resumed: quietly re-check peers we have not heard from recently, so "Not reachable"
     * from before the app was opened does not linger. Throttled to avoid repeated pings.
     */
    fun onResume() {
        refreshPermissions()
        val now = clock.millis()
        if (now - lastAutoCheckMs < AUTO_CHECK_INTERVAL_MS) return
        lastAutoCheckMs = now
        viewModelScope.launch { connectivity.checkAllPeers(onlyUnconfirmed = true) }
    }

    /** Pull-to-refresh: ping every paired phone now. */
    fun refresh() {
        if (_isRefreshing.value) return
        _isRefreshing.value = true
        permissionState.value = permissions.snapshot()
        viewModelScope.launch {
            try {
                connectivity.checkAllPeers(onlyUnconfirmed = false)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun setActiveDevice(id: String) {
        viewModelScope.launch { groupRepository.setActiveDevice(id) }
    }

    fun enableBackgroundService() {
        viewModelScope.launch { serviceController.setEnabled(true) }
    }

    fun onLocalNetworkPermissionResult() {
        refreshPermissions()
        // The LAN node checks the permission when it starts, so restart it after a grant.
        viewModelScope.launch { serviceController.restart() }
    }

    private fun setupOf(p: PermissionSnapshot, serviceEnabled: Boolean) = SetupState(
        needsNotificationPermission = !p.notificationsGranted,
        alertChannelsBlocked = p.notificationsGranted && p.alertChannelsBlocked,
        needsLocalNetworkPermission = p.localNetworkRequired && !p.localNetworkGranted,
        backgroundServiceDisabled = !serviceEnabled,
    )

    private companion object {
        const val RECENT_LIMIT = 6
        const val AUTO_CHECK_INTERVAL_MS = 30_000L
    }
}
