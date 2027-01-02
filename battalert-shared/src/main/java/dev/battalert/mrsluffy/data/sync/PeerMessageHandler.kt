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
package dev.battalert.mrsluffy.data.sync

import androidx.room.withTransaction
import dev.battalert.mrsluffy.data.local.db.BattAlertDatabase
import dev.battalert.mrsluffy.data.local.db.BatteryEventEntity
import dev.battalert.mrsluffy.data.local.db.DeviceEntity
import dev.battalert.mrsluffy.data.network.PeerLinkTracker
import dev.battalert.mrsluffy.data.pairing.PairingCoordinator
import dev.battalert.mrsluffy.data.remote.IncomingMessageHandler
import dev.battalert.mrsluffy.data.remote.PeerContext
import dev.battalert.mrsluffy.data.remote.protocol.Ack
import dev.battalert.mrsluffy.data.remote.protocol.AckResult
import dev.battalert.mrsluffy.data.remote.protocol.ActiveChangedBody
import dev.battalert.mrsluffy.data.remote.protocol.BatteryEventBody
import dev.battalert.mrsluffy.data.remote.protocol.Envelope
import dev.battalert.mrsluffy.data.remote.protocol.MembersBody
import dev.battalert.mrsluffy.data.remote.protocol.OfflineBody
import dev.battalert.mrsluffy.data.remote.protocol.PairRequest
import dev.battalert.mrsluffy.data.remote.protocol.PingBody
import dev.battalert.mrsluffy.data.remote.protocol.Pong
import dev.battalert.mrsluffy.data.remote.protocol.Reply
import dev.battalert.mrsluffy.data.remote.protocol.SettingsBody
import dev.battalert.mrsluffy.data.remote.protocol.StatusBody
import dev.battalert.mrsluffy.domain.model.BatteryEventType
import dev.battalert.mrsluffy.domain.model.ChargingStatus
import dev.battalert.mrsluffy.domain.model.FieldLimits
import dev.battalert.mrsluffy.domain.model.NotificationOutcome
import dev.battalert.mrsluffy.domain.repository.DeviceRepository
import dev.battalert.mrsluffy.domain.repository.SyncScheduler
import dev.battalert.mrsluffy.platform.notification.ChargingEventNotifier
import java.time.Clock
import java.time.Duration
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * Handles every authenticated inbound message. Identity comes only from the TLS key: the sender's
 * claimed id must match the paired device that owns the presented key, otherwise it is rejected.
 * IP addresses are recorded as reachability hints, never used for trust.
 */
@Singleton
class PeerMessageHandler @Inject constructor(
    private val db: BattAlertDatabase,
    private val deviceRepository: DeviceRepository,
    private val merger: ReplicationMerger,
    // Provider breaks the cycle PairingCoordinator -> transport -> ... -> handler.
    private val pairing: Provider<PairingCoordinator>,
    private val notifier: ChargingEventNotifier,
    private val links: PeerLinkTracker,
    private val syncScheduler: SyncScheduler,
    private val statusBodyFactory: StatusBodyFactory,
    private val clock: Clock,
) : IncomingMessageHandler {

    override suspend fun handle(peer: PeerContext, envelope: Envelope): Reply {
        if (envelope.v < 1) return reject(envelope, "unsupported_version")
        val self = deviceRepository.ensureSelf()
        if (envelope.destinationDeviceId != self.id) return reject(envelope, "wrong_destination")

        val body = envelope.body
        if (body is PairRequest) return pairing.get().handlePairRequest(peer, envelope, body)

        val sender = db.deviceDao().getByFingerprint(peer.fingerprint) ?: return reject(envelope, NOT_PAIRED)
        if (sender.id != envelope.sourceDeviceId) return reject(envelope, "identity_mismatch")

        val now = clock.millis()
        db.deviceDao().markSeen(sender.id, now, peer.remoteHost, null)
        links.onSuccess(sender.id)
        // The peer is reachable right now: flush anything queued for it.
        if (db.outboxDao().resetBackoffFor(sender.id, now) > 0) syncScheduler.requestSync()

        return when (body) {
            is BatteryEventBody -> handleEvent(sender, envelope, body, now)

            is StatusBody -> {
                if (!applyStatus(sender, body, self.id, peer.remoteHost, now)) return reject(envelope, "identity_mismatch")
                accept(envelope)
            }

            is PingBody -> {
                if (!applyStatus(sender, body.status, self.id, peer.remoteHost, now)) return reject(envelope, "identity_mismatch")
                Pong(envelope.messageId, statusBodyFactory.build())
            }

            is ActiveChangedBody -> {
                db.withTransaction { merger.mergeGroup(body.group, self.id) }
                accept(envelope)
            }

            is SettingsBody -> {
                db.withTransaction { merger.mergeSettings(body.settings) }
                accept(envelope)
            }

            is MembersBody -> {
                var contactNew = false
                db.withTransaction {
                    if (merger.applyRemovals(body.removed, self.id)) return@withTransaction
                    body.added.forEach { if (merger.mergeMember(it, self.id)) contactNew = true }
                }
                if (contactNew) syncScheduler.requestSync()
                accept(envelope)
            }

            OfflineBody -> {
                links.onPeerOffline(sender.id)
                accept(envelope)
            }

            is PairRequest -> error("handled above")
        }
    }

    private suspend fun handleEvent(sender: DeviceEntity, envelope: Envelope, body: BatteryEventBody, now: Long): Reply {
        val type = BatteryEventType.entries.firstOrNull { it.name == body.eventType } ?: return reject(envelope, "unknown_event")
        if (body.percentage != null && body.percentage !in 0..100) return reject(envelope, "invalid_percentage")
        if (body.threshold != null && body.threshold !in 0..100) return reject(envelope, "invalid_threshold")
        if (body.eventId != envelope.messageId) return reject(envelope, "id_mismatch")

        val inserted = db.withTransaction {
            val rowId = db.batteryEventDao().insert(
                BatteryEventEntity(
                    id = body.eventId,
                    sourceDeviceId = sender.id,
                    type = type.name,
                    percentage = body.percentage,
                    chargingStatus = body.chargingStatus.take(FieldLimits.STATUS),
                    sessionId = body.sessionId.take(FieldLimits.SESSION_ID),
                    threshold = body.threshold,
                    occurredAt = body.occurredAtMs,
                    receivedAt = now,
                    notificationOutcome = if (body.notify) NotificationOutcome.PENDING.name else NotificationOutcome.NOT_ROUTED.name,
                ),
            )
            // Events also refresh the sender's snapshot (only if newer than what we have).
            db.deviceDao().updateBattery(
                id = sender.id,
                percentage = body.percentage,
                status = body.chargingStatus.take(FieldLimits.STATUS).ifBlank { ChargingStatus.UNKNOWN.name },
                source = sender.chargingSource,
                pluggedIn = type != BatteryEventType.CHARGING_STOPPED,
                observedAt = body.occurredAtMs,
                updatedAt = now,
            )
            rowId != -1L
        }
        // Age on the sender's clock (sentAt and occurredAt come from the same clock).
        val age = Duration.ofMillis((envelope.sentAtMs - body.occurredAtMs).coerceAtLeast(0))
        val outcome = notifier.process(body.eventId, body.notify, age)
        return Ack(
            messageId = envelope.messageId,
            result = if (inserted) AckResult.ACCEPTED else AckResult.DUPLICATE,
            displayed = if (body.notify) outcome.displayed else null,
            reason = outcome.name,
        )
    }

    /**
     * Status reported by [senderId] in a PONG reply to our ping. The reply came over a session
     * pinned to that peer's key, so it is as trustworthy as an inbound status message.
     */
    suspend fun applyPongStatus(senderId: String, body: StatusBody, remoteHost: String?) {
        val sender = db.deviceDao().get(senderId)?.takeIf { it.removedVersion == null } ?: return
        applyStatus(sender, body, deviceRepository.ensureSelf().id, remoteHost, clock.millis())
    }

    /** @return false if the status claims to be from a different device than the authenticated sender. */
    private suspend fun applyStatus(sender: DeviceEntity, body: StatusBody, selfId: String, remoteHost: String?, now: Long): Boolean {
        if (body.device.id != sender.id) return false
        db.withTransaction {
            body.battery?.let { b ->
                db.deviceDao().updateBattery(
                    id = sender.id,
                    percentage = b.percentage?.takeIf { it in 0..100 },
                    status = b.status.take(FieldLimits.STATUS),
                    source = b.source.take(FieldLimits.STATUS),
                    pluggedIn = b.pluggedIn,
                    observedAt = b.observedAtMs,
                    updatedAt = now,
                )
            }
            // Hardware facts come from the owner itself; the name follows LWW like everything else.
            db.deviceDao().get(sender.id)?.let { current ->
                var updated = current.copy(
                    model = body.device.model.take(FieldLimits.HARDWARE_FIELD).ifBlank { current.model },
                    manufacturer = body.device.manufacturer.take(FieldLimits.HARDWARE_FIELD).ifBlank { current.manufacturer },
                    androidVersion = body.device.androidVersion.take(FieldLimits.HARDWARE_FIELD).ifBlank { current.androidVersion },
                )
                if (body.device.nameVersion > current.nameVersion && body.device.name.isNotBlank()) {
                    updated = updated.copy(name = body.device.name.take(FieldLimits.DEVICE_NAME), nameVersion = body.device.nameVersion)
                }
                val port = body.listenPort?.takeIf { it in 1..65535 }
                if (remoteHost != null && port != null) updated = updated.copy(lastHost = remoteHost, lastPort = port)
                if (updated != current) db.deviceDao().upsert(updated)
            }
            if (merger.applyRemovals(body.removed, selfId)) return@withTransaction
            merger.mergeGroup(body.group, selfId)
            body.members.forEach { merger.mergeMember(it, selfId) }
            body.settings.forEach { merger.mergeSettings(it) }
        }
        return true
    }

    private fun accept(envelope: Envelope) = Ack(envelope.messageId, AckResult.ACCEPTED)

    private fun reject(envelope: Envelope, reason: String) = Ack(envelope.messageId, AckResult.REJECTED, reason = reason)

    companion object {
        const val NOT_PAIRED = "not_paired"
    }
}
