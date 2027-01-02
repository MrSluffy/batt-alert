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
package dev.battalert.mrsluffy.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.battalert.mrsluffy.common.stateInWhileSubscribed
import dev.battalert.mrsluffy.data.local.prefs.LocalPreferences
import dev.battalert.mrsluffy.data.local.prefs.LocalSettings
import dev.battalert.mrsluffy.data.local.prefs.ThemePreference
import dev.battalert.mrsluffy.domain.model.GroupState
import dev.battalert.mrsluffy.domain.repository.DeviceRepository
import dev.battalert.mrsluffy.domain.repository.GroupRepository
import dev.battalert.mrsluffy.platform.permission.PermissionSnapshot
import dev.battalert.mrsluffy.platform.permission.PermissionStatusProvider
import dev.battalert.mrsluffy.service.BackgroundServiceController
import java.time.Duration
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class SettingsUiState(val group: GroupState, val local: LocalSettings, val permissions: PermissionSnapshot, val hasPeers: Boolean)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val groupRepository: GroupRepository,
    private val deviceRepository: DeviceRepository,
    private val prefs: LocalPreferences,
    private val permissionProvider: PermissionStatusProvider,
    private val serviceController: BackgroundServiceController,
) : ViewModel() {

    private val permissions = MutableStateFlow(permissionProvider.snapshot())

    val uiState: StateFlow<SettingsUiState?> = combine(
        groupRepository.observe(),
        prefs.settings,
        permissions,
        deviceRepository.observeDevices().map { list -> list.any { !it.isSelf } },
    ) { group, local, perms, hasPeers -> SettingsUiState(group, local, perms, hasPeers) }
        .stateInWhileSubscribed(viewModelScope, null)

    fun refreshPermissions() {
        permissions.value = permissionProvider.snapshot()
    }

    fun onLocalNetworkPermissionResult() {
        refreshPermissions()
        viewModelScope.launch { serviceController.restart() }
    }

    fun setDefaultThreshold(value: Int) = viewModelScope.launch { groupRepository.setDefaultThreshold(value) }

    fun setFallback(enabled: Boolean, delayMinutes: Int) =
        viewModelScope.launch { groupRepository.setFallback(enabled, Duration.ofMinutes(delayMinutes.toLong())) }

    fun setBackgroundService(enabled: Boolean) = viewModelScope.launch { serviceController.setEnabled(enabled) }

    fun setTheme(theme: ThemePreference) = viewModelScope.launch { prefs.setTheme(theme) }

    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { prefs.setDynamicColor(enabled) }

    fun leaveGroup() = viewModelScope.launch { deviceRepository.leaveGroup() }
}
