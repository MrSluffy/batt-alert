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

import dev.battalert.mrsluffy.data.local.db.OutboxDao
import dev.battalert.mrsluffy.data.local.db.OutboxEntity
import dev.battalert.mrsluffy.data.remote.protocol.Body
import dev.battalert.mrsluffy.data.remote.protocol.Protocol
import java.time.Clock
import java.time.Duration
import java.util.UUID
import javax.inject.Inject
import kotlinx.serialization.encodeToString

enum class OutboxKind { EVENT, STATUS, CONTROL }

enum class OutboxState { PENDING, DELIVERED, FAILED, EXPIRED }

/**
 * Builds outbox rows for outgoing protocol messages. Callers insert them (often inside a Room
 * transaction together with the state change they replicate) and then call SyncScheduler.
 */
class OutboxFactory @Inject constructor(private val clock: Clock) {

    fun rows(
        destinations: Collection<String>,
        body: Body,
        kind: OutboxKind,
        ttl: Duration,
        messageId: String = UUID.randomUUID().toString(),
        notifyFor: (String) -> Boolean = { false },
        isFallback: Boolean = false,
    ): List<OutboxEntity> {
        val now = clock.millis()
        val payload = Protocol.json.encodeToString<Body>(body)
        return destinations.map { dest ->
            OutboxEntity(
                messageId = messageId,
                destinationDeviceId = dest,
                kind = kind.name,
                payload = payload,
                notify = notifyFor(dest),
                isFallback = isFallback,
                fallbackTriggered = false,
                createdAt = now,
                expiresAt = now + ttl.toMillis(),
                state = OutboxState.PENDING.name,
                attempts = 0,
                nextAttemptAt = now,
                lastAttemptAt = null,
                deliveredAt = null,
                peerDisplayed = null,
                lastError = null,
            )
        }
    }

    /** Replicated control message (membership, settings, active device) to each of [destinations]. */
    fun control(destinations: Collection<String>, body: Body): List<OutboxEntity> =
        rows(destinations, body, OutboxKind.CONTROL, CONTROL_TTL)

    /** Coalesced status row: one per destination, latest payload replaces older ones. */
    fun statusRow(destination: String, body: Body): OutboxEntity =
        rows(listOf(destination), body, OutboxKind.STATUS, STATUS_TTL, messageId = STATUS_MESSAGE_ID).single()

    companion object {
        const val STATUS_MESSAGE_ID = "status"
        val CONTROL_TTL: Duration = Duration.ofDays(7)
        val STATUS_TTL: Duration = Duration.ofHours(6)
    }
}

/** Convenience to enqueue rows outside a larger transaction. */
suspend fun OutboxDao.enqueue(rows: List<OutboxEntity>) {
    if (rows.isNotEmpty()) upsertAll(rows)
}
