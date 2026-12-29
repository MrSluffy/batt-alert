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
package dev.battalert.mrsluffy.domain.usecase

import dev.battalert.mrsluffy.domain.model.ConnectionState
import dev.battalert.mrsluffy.domain.model.Device
import dev.battalert.mrsluffy.domain.repository.ConnectivityRepository
import dev.battalert.mrsluffy.domain.repository.DeviceRepository
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** A device plus its live link state and whether its battery snapshot can be trusted as current. */
data class DeviceOverview(
    val device: Device,
    /** Null for this phone. */
    val connection: ConnectionState?,
    val batteryStale: Boolean,
)

class ObserveDeviceOverviewsUseCase @Inject constructor(
    private val devices: DeviceRepository,
    private val connectivity: ConnectivityRepository,
    private val clock: Clock,
) {
    operator fun invoke(): Flow<List<DeviceOverview>> =
        combine(devices.observeDevices(), connectivity.observePeerConnections()) { list, connections ->
            val now = clock.instant()
            list.map { d ->
                DeviceOverview(
                    device = d,
                    connection = if (d.isSelf) null else connections.getValue(d.id),
                    // This phone's own snapshot is live; a peer's is only as fresh as its last update.
                    batteryStale = !d.isSelf && (d.battery?.isStale(now) ?: true),
                )
            }
        }
}
