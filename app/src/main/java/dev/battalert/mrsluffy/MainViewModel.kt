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
package dev.battalert.mrsluffy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.battalert.mrsluffy.data.local.prefs.LocalPreferences
import dev.battalert.mrsluffy.data.local.prefs.LocalSettings
import dev.battalert.mrsluffy.domain.repository.BatteryRepository
import dev.battalert.mrsluffy.domain.repository.DeviceRepository
import dev.battalert.mrsluffy.service.BackgroundServiceController
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class MainViewModel @Inject constructor(
    prefs: LocalPreferences,
    private val batteryRepository: BatteryRepository,
    private val deviceRepository: DeviceRepository,
    private val serviceController: BackgroundServiceController,
) : ViewModel() {

    val settings: StateFlow<LocalSettings?> = prefs.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private var foregroundJob: Job? = null

    /**
     * App became visible: make sure this phone is registered, (re)start the background service
     * (allowed from the foreground), and track the battery live while visible so alerts work
     * even if the user disabled the service.
     */
    fun onAppStarted() {
        if (foregroundJob?.isActive == true) return
        foregroundJob = viewModelScope.launch {
            deviceRepository.ensureSelf()
            serviceController.startIfEnabled()
            batteryRepository.recordWhileActive()
        }
    }

    fun onAppStopped() {
        foregroundJob?.cancel()
        foregroundJob = null
    }
}
