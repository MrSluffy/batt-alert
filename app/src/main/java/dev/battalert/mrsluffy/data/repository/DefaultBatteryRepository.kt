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
package dev.battalert.mrsluffy.data.repository

import dev.battalert.mrsluffy.data.charging.ChargingEventRecorder
import dev.battalert.mrsluffy.domain.model.BatteryState
import dev.battalert.mrsluffy.domain.repository.BatteryRepository
import dev.battalert.mrsluffy.platform.battery.BatteryMonitorDataSource
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChangedBy

class DefaultBatteryRepository @Inject constructor(
    private val dataSource: BatteryMonitorDataSource,
    private val recorder: ChargingEventRecorder,
) : BatteryRepository {
    override fun observeBatteryState(): Flow<BatteryState> = dataSource.observe()

    override suspend fun recordWhileActive() {
        dataSource.observe()
            .distinctUntilChangedBy { Triple(it.percentage, it.status, it.source) }
            .collect { recorder.record(it) }
    }
}
