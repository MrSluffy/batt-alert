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

import dev.battalert.mrsluffy.data.local.db.BattAlertDatabase
import dev.battalert.mrsluffy.data.local.db.BatteryEventEntity
import dev.battalert.mrsluffy.data.local.db.OutboxEntity
import dev.battalert.mrsluffy.data.mapper.enumOr
import dev.battalert.mrsluffy.data.mapper.toDomain
import dev.battalert.mrsluffy.domain.model.NotificationOutcome
import dev.battalert.mrsluffy.domain.repository.DeliveryState
import dev.battalert.mrsluffy.domain.repository.DeliveryStatus
import dev.battalert.mrsluffy.domain.repository.EventHistoryItem
import dev.battalert.mrsluffy.domain.repository.EventRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class DefaultEventRepository @Inject constructor(db: BattAlertDatabase) : EventRepository {
    private val events = db.batteryEventDao()
    private val outbox = db.outboxDao()

    override fun observeRecent(limit: Int): Flow<List<EventHistoryItem>> =
        combine(events.observeRecent(limit), outbox.observeEventDeliveries(), ::join)

    override fun observeForDevice(deviceId: String, limit: Int): Flow<List<EventHistoryItem>> =
        combine(events.observeForDevice(deviceId, limit), outbox.observeEventDeliveries(), ::join)

    override fun observePendingDeliveries(): Flow<Int> = outbox.observePendingCount()

    private fun join(list: List<BatteryEventEntity>, deliveries: List<OutboxEntity>): List<EventHistoryItem> {
        val byMessage = deliveries.groupBy { it.messageId }
        return list.map { e ->
            EventHistoryItem(
                event = e.toDomain(),
                localOutcome = enumOr(e.notificationOutcome, NotificationOutcome.NOT_ROUTED),
                deliveries = byMessage[e.id].orEmpty().map {
                    DeliveryStatus(
                        destinationDeviceId = it.destinationDeviceId,
                        state = enumOr(it.state, DeliveryState.PENDING),
                        notifyRequested = it.notify,
                        displayed = it.peerDisplayed,
                        attempts = it.attempts,
                        isFallback = it.isFallback,
                    )
                },
            )
        }
    }
}
