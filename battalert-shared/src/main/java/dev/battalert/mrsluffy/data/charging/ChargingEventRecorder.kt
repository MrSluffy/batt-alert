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
package dev.battalert.mrsluffy.data.charging

import androidx.room.withTransaction
import dev.battalert.mrsluffy.data.local.db.BattAlertDatabase
import dev.battalert.mrsluffy.data.local.db.BatteryEventEntity
import dev.battalert.mrsluffy.data.local.db.TrackerStateEntity
import dev.battalert.mrsluffy.data.mapper.toEntity
import dev.battalert.mrsluffy.data.remote.protocol.BatteryEventBody
import dev.battalert.mrsluffy.data.remote.protocol.Protocol
import dev.battalert.mrsluffy.data.sync.OutboxFactory
import dev.battalert.mrsluffy.data.sync.OutboxKind
import dev.battalert.mrsluffy.data.sync.StatusBodyFactory
import dev.battalert.mrsluffy.data.sync.enqueue
import dev.battalert.mrsluffy.domain.charging.ChargingSessionTracker
import dev.battalert.mrsluffy.domain.charging.TrackerState
import dev.battalert.mrsluffy.domain.model.BatteryEvent
import dev.battalert.mrsluffy.domain.model.BatteryState
import dev.battalert.mrsluffy.domain.model.NotificationOutcome
import dev.battalert.mrsluffy.domain.repository.DeviceRepository
import dev.battalert.mrsluffy.domain.repository.GroupRepository
import dev.battalert.mrsluffy.domain.repository.SyncScheduler
import dev.battalert.mrsluffy.domain.routing.EventRoutingPolicy
import dev.battalert.mrsluffy.platform.notification.ChargingEventNotifier
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

@Serializable
private data class RecorderState(
    val tracker: TrackerState = TrackerState(),
    val lastPublishedPercentage: Int? = null,
    val lastPublishedPlugged: Boolean? = null,
)

/**
 * Single entry point for battery snapshots of *this* device, from any source (service receiver,
 * manifest power receiver, app UI, boot). Idempotent: replaying the same snapshot is harmless.
 *
 * In one Room transaction it updates the tracker, stores generated events, updates this device's
 * snapshot and enqueues outbound copies. A crash at any point either keeps everything or nothing,
 * so events are neither lost nor duplicated.
 */
@Singleton
class ChargingEventRecorder @Inject constructor(
    private val db: BattAlertDatabase,
    private val deviceRepository: DeviceRepository,
    private val groupRepository: GroupRepository,
    private val outboxFactory: OutboxFactory,
    private val statusBodyFactory: StatusBodyFactory,
    private val notifier: ChargingEventNotifier,
    private val syncScheduler: SyncScheduler,
    private val clock: Clock,
) {
    private val mutex = Mutex()
    private val tracker = ChargingSessionTracker(newSessionId = { UUID.randomUUID().toString() })

    suspend fun record(state: BatteryState): List<BatteryEvent> = mutex.withLock {
        val self = deviceRepository.ensureSelf()
        val group = groupRepository.current()
        val thresholds = if (self.settings.thresholdEnabled) {
            setOf(self.settings.effectiveThreshold(group.defaultThreshold))
        } else {
            emptySet()
        }
        val now = clock.millis()

        val (events, localAlerts, enqueued) = db.withTransaction {
            val trackerDao = db.trackerStateDao()
            val prev = trackerDao.get()?.let { runCatching { Protocol.json.decodeFromString<RecorderState>(it.json) }.getOrNull() }
                ?: RecorderState()
            val result = tracker.process(prev.tracker, state, thresholds)

            db.deviceDao().updateBattery(
                id = self.id,
                percentage = state.percentage,
                status = state.status.name,
                source = state.source.name,
                pluggedIn = result.state.pluggedIn,
                observedAt = state.timestamp.toEpochMilli(),
                updatedAt = now,
            )

            val peers = db.deviceDao().getPeers().map { it.id }
            val plan = EventRoutingPolicy.route(self.id, group.activeDeviceId, peers)
            val notifyByDest = plan.deliveries.associate { it.destinationDeviceId to it.notify }

            val domainEvents = result.events.map {
                BatteryEvent(
                    id = UUID.randomUUID().toString(),
                    sourceDeviceId = self.id,
                    type = it.type,
                    batteryPercentage = it.percentage,
                    chargingStatus = it.status,
                    sessionId = it.sessionId,
                    thresholdPercentage = it.threshold,
                    occurredAt = it.occurredAt,
                    receivedAt = Instant.ofEpochMilli(now),
                )
            }
            val entities = domainEvents.map {
                it.toEntity(if (plan.notifyLocally) NotificationOutcome.PENDING else NotificationOutcome.NOT_ROUTED)
            }
            entities.forEach { db.batteryEventDao().insert(it) }

            var queued = false
            entities.forEach { e ->
                val rows = outboxFactory.rows(
                    destinations = peers,
                    body = e.toBody(),
                    kind = OutboxKind.EVENT,
                    ttl = EVENT_DELIVERY_TTL,
                    messageId = e.id,
                    notifyFor = { notifyByDest[it] == true },
                )
                db.outboxDao().enqueue(rows)
                queued = queued || rows.isNotEmpty()
            }

            // Coalesced status update for dashboards on other phones, sent only on meaningful change.
            var publishedPct = prev.lastPublishedPercentage
            var publishedPlugged = prev.lastPublishedPlugged
            if (peers.isNotEmpty() && shouldPublish(prev, state.percentage, result.state.pluggedIn)) {
                statusBodyFactory.build()?.let { body ->
                    db.outboxDao().enqueue(peers.map { outboxFactory.statusRow(it, body) })
                    queued = true
                }
                publishedPct = state.percentage
                publishedPlugged = result.state.pluggedIn
            }

            trackerDao.upsert(
                TrackerStateEntity(
                    json = Protocol.json.encodeToString(
                        RecorderState.serializer(),
                        RecorderState(result.state, publishedPct, publishedPlugged),
                    ),
                ),
            )
            Triple(domainEvents, if (plan.notifyLocally) entities else emptyList(), queued)
        }

        localAlerts.forEach { notifier.processLocal(it) }
        if (enqueued) syncScheduler.requestSync()
        events
    }

    private fun shouldPublish(prev: RecorderState, pct: Int?, plugged: Boolean): Boolean {
        if (prev.lastPublishedPlugged != plugged) return true
        val last = prev.lastPublishedPercentage ?: return pct != null
        if (pct == null) return false
        // Every 1% change, charging or not, so all phones show the same number. BATTERY_CHANGED is
        // event-driven, so this is at most ~100 tiny messages per peer per full discharge.
        return pct != last
    }

    private fun BatteryEventEntity.toBody() = BatteryEventBody(
        eventId = id,
        eventType = type,
        percentage = percentage,
        chargingStatus = chargingStatus,
        sessionId = sessionId,
        threshold = threshold,
        occurredAtMs = occurredAt,
        notify = false, // Set per destination at send time from OutboxEntity.notify.
    )

    companion object {
        /** Events are retried this long for history; notification TTL is shorter and enforced by receivers. */
        val EVENT_DELIVERY_TTL: Duration = Duration.ofHours(24)
    }
}
