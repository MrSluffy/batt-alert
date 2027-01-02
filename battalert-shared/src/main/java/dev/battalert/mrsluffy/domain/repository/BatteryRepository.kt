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
package dev.battalert.mrsluffy.domain.repository

import dev.battalert.mrsluffy.domain.model.BatteryState
import kotlinx.coroutines.flow.Flow

interface BatteryRepository {
    /**
     * Emits this device's battery state, starting with the current sticky value.
     * Event-driven: no polling. Collection registers/unregisters the platform receiver.
     */
    fun observeBatteryState(): Flow<BatteryState>

    /**
     * Observes this device's battery and records every meaningful change (charging events,
     * thresholds, status for peers) until cancelled. Used while the app is visible so alerts
     * work even if the background service is disabled.
     */
    suspend fun recordWhileActive()
}
