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

import dev.battalert.mrsluffy.domain.model.BatteryEvent
import dev.battalert.mrsluffy.domain.model.Device
import dev.battalert.mrsluffy.domain.model.DeviceSettings
import dev.battalert.mrsluffy.domain.model.GroupState
import dev.battalert.mrsluffy.domain.model.NotificationOutcome
import java.time.Duration
import kotlinx.coroutines.flow.Flow

interface DeviceRepository {
    /** All paired devices including this one, this one first. */
    fun observeDevices(): Flow<List<Device>>
    fun observeDevice(id: String): Flow<Device?>

    /** Registers this installation on first call and returns it. */
    suspend fun ensureSelf(): Device

    suspend fun rename(id: String, name: String)
    suspend fun updateSettings(settings: DeviceSettings)

    /** Unpairs a peer on every device in the group. */
    suspend fun removeDevice(id: String)

    /** Forget every peer locally (leave the group). */
    suspend fun leaveGroup()
}

interface GroupRepository {
    fun observe(): Flow<GroupState>
    suspend fun current(): GroupState
    suspend fun setActiveDevice(deviceId: String)
    suspend fun setDefaultThreshold(threshold: Int)
    suspend fun setFallback(enabled: Boolean, delay: Duration)
}

enum class DeliveryState { PENDING, DELIVERED, FAILED, EXPIRED }

/** Transport status of one copy of an event. Distinct from whether it was displayed. */
data class DeliveryStatus(
    val destinationDeviceId: String,
    val state: DeliveryState,
    val notifyRequested: Boolean,
    val displayed: Boolean?,
    val attempts: Int,
    val isFallback: Boolean,
)

data class EventHistoryItem(val event: BatteryEvent, val localOutcome: NotificationOutcome, val deliveries: List<DeliveryStatus>)

interface EventRepository {
    fun observeRecent(limit: Int = 50): Flow<List<EventHistoryItem>>
    fun observeForDevice(deviceId: String, limit: Int = 50): Flow<List<EventHistoryItem>>
    fun observePendingDeliveries(): Flow<Int>
}

/** Wakes the outbound synchronization machinery. Safe to call often. */
fun interface SyncScheduler {
    fun requestSync()
}
