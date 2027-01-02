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

import android.util.Log
import androidx.room.withTransaction
import dev.battalert.mrsluffy.data.local.db.BattAlertDatabase
import dev.battalert.mrsluffy.data.local.db.DeviceEntity
import dev.battalert.mrsluffy.data.local.db.OutboxEntity
import dev.battalert.mrsluffy.data.network.EndpointResolver
import dev.battalert.mrsluffy.data.network.PeerLinkTracker
import dev.battalert.mrsluffy.data.remote.LocalEventTransport
import dev.battalert.mrsluffy.data.remote.protocol.Ack
import dev.battalert.mrsluffy.data.remote.protocol.AckResult
import dev.battalert.mrsluffy.data.remote.protocol.BatteryEventBody
import dev.battalert.mrsluffy.data.remote.protocol.Body
import dev.battalert.mrsluffy.data.remote.protocol.Envelope
import dev.battalert.mrsluffy.data.remote.protocol.Protocol
import dev.battalert.mrsluffy.data.remote.protocol.Reply
import dev.battalert.mrsluffy.domain.repository.DeviceRepository
import dev.battalert.mrsluffy.domain.repository.GroupRepository
import dev.battalert.mrsluffy.domain.routing.FallbackPolicy
import dev.battalert.mrsluffy.domain.sync.RetryPolicy
import dev.battalert.mrsluffy.platform.network.LocalNetworkPermission
import dev.battalert.mrsluffy.platform.network.WakeLocks
import java.io.IOException
import java.time.Clock
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class SyncRunResult(
    /** Earliest time something is due again, or null if nothing is pending. */
    val nextAttemptAtMs: Long?,
    /** At least one destination had no working endpoint; a discovery window would help. */
    val needsDiscovery: Boolean,
)

/**
 * Delivers the outbox. One authenticated session per destination per run, sending that
 * destination's due messages in order. Safe to run from the service loop and from WorkManager:
 * runs are serialized and every message is idempotent on the receiver.
 */
@Singleton
class OutboxProcessor @Inject constructor(
    private val db: BattAlertDatabase,
    private val transport: LocalEventTransport,
    private val endpoints: EndpointResolver,
    private val links: PeerLinkTracker,
    private val deviceRepository: DeviceRepository,
    private val groupRepository: GroupRepository,
    private val outboxFactory: OutboxFactory,
    private val permission: LocalNetworkPermission,
    private val wakeLocks: WakeLocks,
    private val clock: Clock,
) {
    private val mutex = Mutex()
    private val outbox = db.outboxDao()

    suspend fun runOnce(): SyncRunResult = mutex.withLock {
        val now = clock.millis()
        outbox.expire(now)
        outbox.pruneFinished(now - RETENTION.toMillis())
        db.batteryEventDao().deleteOlderThan(now - HISTORY_RETENTION.toMillis())
        if (!permission.isGranted()) return SyncRunResult(outbox.nextAttemptAt(), needsDiscovery = false)

        applyFallback(now)

        var needsDiscovery = false
        val due = outbox.due(now, BATCH_LIMIT).groupBy { it.destinationDeviceId }
        for ((destinationId, rows) in due) {
            val destination = db.deviceDao().get(destinationId)
            val fingerprint = destination?.keyFingerprint
            if (destination == null || fingerprint == null) {
                outbox.deleteForDestination(destinationId)
                continue
            }
            val delivered = deliver(destination, fingerprint, rows)
            if (!delivered) needsDiscovery = true
        }
        SyncRunResult(outbox.nextAttemptAt(), needsDiscovery)
    }

    private suspend fun deliver(destination: DeviceEntity, fingerprint: String, rows: List<OutboxEntity>): Boolean {
        val self = deviceRepository.ensureSelf()
        val candidates = endpoints.candidates(destination)
        val envelopes = rows.map { it.toEnvelope(self.id) }
        val now = clock.millis()

        if (candidates.isEmpty()) {
            rows.forEach { markRetry(it, now, "no_endpoint") }
            return false
        }

        links.onAttempt(destination.id)
        var replies: List<Reply>? = null
        var lastError: String? = null
        for (endpoint in candidates) {
            try {
                replies = wakeLocks.withShortWakeLock("tx") { transport.exchange(endpoint, fingerprint, envelopes) }
                db.deviceDao().updateEndpoint(destination.id, endpoint.host, endpoint.port)
                break
            } catch (e: IOException) {
                lastError = e.javaClass.simpleName
            }
        }
        if (replies == null) {
            links.onFailure(destination.id)
            rows.forEach { markRetry(it, now, lastError ?: "unreachable") }
            return false
        }

        links.onSuccess(destination.id)
        db.deviceDao().markSeen(destination.id, now, null, null)
        db.withTransaction {
            rows.zip(replies).forEach { (row, reply) -> applyReply(row, reply, destination, now) }
        }
        return true
    }

    private suspend fun applyReply(row: OutboxEntity, reply: Reply, destination: DeviceEntity, now: Long) {
        val ack = reply as? Ack
        when {
            ack == null -> markRetry(row, now, "unexpected_reply")

            ack.result == AckResult.ACCEPTED || ack.result == AckResult.DUPLICATE -> outbox.updateDelivery(
                messageId = row.messageId, destination = row.destinationDeviceId,
                sentPayload = row.payload, sentNotify = row.notify,
                state = OutboxState.DELIVERED.name, attempts = row.attempts + 1, nextAttemptAt = now,
                lastAttemptAt = now, deliveredAt = now, peerDisplayed = ack.displayed, lastError = ack.reason,
            )

            ack.reason == PeerMessageHandler.NOT_PAIRED -> {
                // The pinned key proves this really is that device, and it no longer trusts us.
                Log.i(TAG, "Peer reports we are no longer paired; removing it locally")
                if (destination.removedVersion == null) db.deviceDao().markRemoved(destination.id, now shl 8)
                outbox.deleteForDestination(destination.id)
                links.forget(destination.id)
            }

            else -> outbox.updateDelivery(
                messageId = row.messageId, destination = row.destinationDeviceId,
                sentPayload = row.payload, sentNotify = row.notify,
                state = OutboxState.FAILED.name, attempts = row.attempts + 1, nextAttemptAt = now,
                lastAttemptAt = now, deliveredAt = null, peerDisplayed = null, lastError = ack.reason,
            )
        }
    }

    private suspend fun markRetry(row: OutboxEntity, now: Long, error: String) {
        val attempts = row.attempts + 1
        val exhausted = RetryPolicy.exhausted(attempts)
        outbox.updateDelivery(
            messageId = row.messageId, destination = row.destinationDeviceId,
            sentPayload = row.payload, sentNotify = row.notify,
            state = if (exhausted) OutboxState.FAILED.name else OutboxState.PENDING.name,
            attempts = attempts, nextAttemptAt = now + RetryPolicy.delayMs(attempts),
            lastAttemptAt = now, deliveredAt = null, peerDisplayed = null, lastError = error,
        )
    }

    /**
     * If the active device has not confirmed an alert in time (offline, notifications off),
     * ask other paired phones to alert instead. Never silently drops the alert.
     */
    private suspend fun applyFallback(now: Long) {
        val group = groupRepository.current()
        if (!group.fallbackEnabled) return
        val candidates = outbox.fallbackCandidates(createdBefore = now - group.fallbackDelay.toMillis(), now = now)
        if (candidates.isEmpty()) return
        val self = deviceRepository.ensureSelf()
        val peers = db.deviceDao().getPeers().map { it.id }
        val online = links.onlinePeerIds()
        db.withTransaction {
            for (row in candidates) {
                val targets = FallbackPolicy.fallbackTargets(self.id, row.destinationDeviceId, peers, online)
                for (target in targets) {
                    val existing = outbox.get(row.messageId, target)
                    if (existing?.notify == true && existing.state != OutboxState.EXPIRED.name) continue
                    val fresh = outboxFactory.rows(
                        destinations = listOf(target),
                        body = Protocol.json.decodeFromString(Body.serializer(), row.payload),
                        kind = OutboxKind.EVENT,
                        ttl = Duration.ofMillis((row.expiresAt - now).coerceAtLeast(60_000)),
                        messageId = row.messageId,
                        notifyFor = { true },
                        isFallback = true,
                    )
                    outbox.upsertAll(fresh)
                }
                outbox.markFallbackTriggered(row.messageId, row.destinationDeviceId)
            }
        }
    }

    private fun OutboxEntity.toEnvelope(selfId: String): Envelope {
        val decoded = Protocol.json.decodeFromString(Body.serializer(), payload)
        // One stored payload per event; whether this destination should alert is per row.
        val body = if (decoded is BatteryEventBody) decoded.copy(notify = notify) else decoded
        return Envelope(
            messageId = messageId,
            sourceDeviceId = selfId,
            destinationDeviceId = destinationDeviceId,
            sentAtMs = clock.millis(),
            body = body,
        )
    }

    private companion object {
        const val TAG = "BattAlertSync"
        const val BATCH_LIMIT = 200
        val RETENTION: Duration = Duration.ofDays(7)
        val HISTORY_RETENTION: Duration = Duration.ofDays(30)
    }
}
