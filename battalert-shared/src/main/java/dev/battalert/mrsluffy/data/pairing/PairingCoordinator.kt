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
package dev.battalert.mrsluffy.data.pairing

import androidx.room.withTransaction
import dev.battalert.mrsluffy.data.local.db.BattAlertDatabase
import dev.battalert.mrsluffy.data.mapper.defaultSettings
import dev.battalert.mrsluffy.data.mapper.toDto
import dev.battalert.mrsluffy.data.mapper.toEntity
import dev.battalert.mrsluffy.data.mapper.toInfoDto
import dev.battalert.mrsluffy.data.mapper.toPeerEntity
import dev.battalert.mrsluffy.data.network.LocalEndpointState
import dev.battalert.mrsluffy.data.network.PeerLinkTracker
import dev.battalert.mrsluffy.data.remote.Endpoint
import dev.battalert.mrsluffy.data.remote.LocalEventTransport
import dev.battalert.mrsluffy.data.remote.PeerContext
import dev.battalert.mrsluffy.data.remote.protocol.Envelope
import dev.battalert.mrsluffy.data.remote.protocol.MembersBody
import dev.battalert.mrsluffy.data.remote.protocol.PairRequest
import dev.battalert.mrsluffy.data.remote.protocol.PairResponse
import dev.battalert.mrsluffy.data.sync.OutboxFactory
import dev.battalert.mrsluffy.data.sync.ReplicationMerger
import dev.battalert.mrsluffy.data.sync.StatusBodyFactory
import dev.battalert.mrsluffy.data.sync.enqueue
import dev.battalert.mrsluffy.domain.model.DeviceIdentifiers
import dev.battalert.mrsluffy.domain.repository.DeviceRepository
import dev.battalert.mrsluffy.domain.repository.InvitationResult
import dev.battalert.mrsluffy.domain.repository.PairedEvent
import dev.battalert.mrsluffy.domain.repository.PairingFailure
import dev.battalert.mrsluffy.domain.repository.PairingRepository
import dev.battalert.mrsluffy.domain.repository.PairingResult
import dev.battalert.mrsluffy.domain.repository.PairingUnavailableReason
import dev.battalert.mrsluffy.domain.repository.SyncScheduler
import dev.battalert.mrsluffy.domain.sync.HybridClock
import dev.battalert.mrsluffy.platform.network.LocalNetworkMonitor
import dev.battalert.mrsluffy.platform.network.LocalNetworkPermission
import dev.battalert.mrsluffy.service.BackgroundServiceController
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * QR pairing.
 *
 * Inviter (shows QR): creates a single-use 256-bit token valid for 5 minutes, kept in memory only
 * as a hash. Joiner (scans): connects over TLS pinning the inviter's fingerprint from the QR and
 * presents its own key; the inviter binds the joiner's claimed identity to the TLS key it proved.
 * Both sides then store each other, and existing members are introduced through the group.
 */
@Singleton
class PairingCoordinator @Inject constructor(
    private val db: BattAlertDatabase,
    private val deviceRepository: DeviceRepository,
    private val transport: LocalEventTransport,
    private val merger: ReplicationMerger,
    private val outboxFactory: OutboxFactory,
    private val statusBodyFactory: StatusBodyFactory,
    private val endpoint: LocalEndpointState,
    private val network: LocalNetworkMonitor,
    private val permission: LocalNetworkPermission,
    private val serviceController: BackgroundServiceController,
    private val links: PeerLinkTracker,
    private val hlc: HybridClock,
    private val syncScheduler: SyncScheduler,
    private val clock: Clock,
) : PairingRepository {

    private class ActiveInvitation(val tokenHash: ByteArray, val expiresAtMs: Long, var failures: Int = 0)

    private val mutex = Mutex()

    @Volatile private var invitation: ActiveInvitation? = null
    private val random = SecureRandom()

    private val _pairedEvents = MutableSharedFlow<PairedEvent>(extraBufferCapacity = 4)
    override val pairedEvents: SharedFlow<PairedEvent> = _pairedEvents

    override suspend fun createInvitation(): InvitationResult {
        if (!permission.isGranted()) return InvitationResult.Unavailable(PairingUnavailableReason.PERMISSION_REQUIRED)
        if (!serviceController.startIfEnabled()) {
            return InvitationResult.Unavailable(PairingUnavailableReason.BACKGROUND_SERVICE_DISABLED)
        }
        val port = withTimeoutOrNull(SERVER_START_TIMEOUT_MS) { endpoint.port.filterNotNull().first() }
            ?: return InvitationResult.Unavailable(PairingUnavailableReason.SERVER_NOT_RUNNING)
        network.refresh()
        val hosts = network.state.value.localAddresses
        if (hosts.isEmpty()) return InvitationResult.Unavailable(PairingUnavailableReason.NO_LOCAL_NETWORK)

        val self = deviceRepository.ensureSelf()
        val fingerprint =
            db.deviceDao().getSelf()?.keyFingerprint ?: return InvitationResult.Unavailable(PairingUnavailableReason.SERVER_NOT_RUNNING)
        val tokenBytes = ByteArray(TOKEN_BYTES).also(random::nextBytes)
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes)
        val expires = clock.millis() + INVITATION_TTL.toMillis()
        invitation = ActiveInvitation(sha256(token), expires)
        val payload = PairingCodec.encode(
            PairingInvitation(
                deviceId = self.id,
                deviceName = self.name,
                fingerprint = fingerprint,
                hosts = hosts.take(8),
                port = port,
                token = token,
                expiresAtMs = expires,
            ),
        )
        return InvitationResult.Ready(payload, Instant.ofEpochMilli(expires))
    }

    override fun cancelInvitation() {
        invitation = null
    }

    /** Inviter side; called by the inbound message handler for an (as yet) untrusted TLS peer. */
    suspend fun handlePairRequest(peer: PeerContext, envelope: Envelope, request: PairRequest): PairResponse = mutex.withLock {
        val current = invitation ?: return reject("no_invitation")
        if (clock.millis() > current.expiresAtMs) {
            invitation = null
            return reject("expired")
        }
        if (!MessageDigest.isEqual(sha256(request.token), current.tokenHash)) {
            if (++current.failures >= MAX_FAILURES) invitation = null
            return reject("invalid_token")
        }
        val info = request.device
        val self = deviceRepository.ensureSelf()
        val identityOk = info.keyFingerprint == peer.fingerprint &&
            DeviceIdentifiers.isKeyFingerprint(info.keyFingerprint) &&
            envelope.sourceDeviceId == info.id &&
            DeviceIdentifiers.isDeviceId(info.id) && info.id != self.id
        if (!identityOk) return reject("identity_mismatch")

        invitation = null // single use
        val now = clock.millis()
        val response = db.withTransaction {
            val joined = info.toPeerEntity(
                memberVersion = hlc.next(),
                pairedAt = now,
                host = peer.remoteHost,
                port = info.port,
                lastSeenAt = now,
            )
            db.deviceDao().upsert(joined)
            if (db.deviceSettingsDao().get(info.id) == null) db.deviceSettingsDao().upsert(defaultSettings(info.id))

            val others = db.deviceDao().getPeers().filter { it.id != info.id }
            db.outboxDao().enqueue(
                outboxFactory.control(others.map { it.id }, MembersBody(added = listOf(joined.toInfoDto()), removed = emptyList())),
            )
            statusBodyFactory.build()?.let { db.outboxDao().enqueue(listOf(outboxFactory.statusRow(info.id, it))) }

            val selfRow = db.deviceDao().getSelf()!!
            PairResponse(
                accepted = true,
                device = selfRow.toInfoDto().copy(host = null, port = endpoint.port.value),
                members = others.map { it.toInfoDto() },
                group = db.groupStateDao().get()?.toDto(),
                settings = db.deviceSettingsDao().getAll().map { it.toDto() },
            )
        }
        links.onSuccess(info.id)
        _pairedEvents.tryEmit(PairedEvent(info.id, info.name))
        syncScheduler.requestSync()
        response
    }

    /** Joiner side. */
    override suspend fun acceptInvitation(qrPayload: String): PairingResult {
        val inv = PairingCodec.decode(qrPayload.trim()) ?: return PairingResult.Failure(PairingFailure.INVALID_CODE)
        val self = deviceRepository.ensureSelf()
        if (inv.deviceId == self.id) return PairingResult.Failure(PairingFailure.OWN_CODE)
        // The inviter enforces expiry on its own clock; this is only a coarse local check.
        if (clock.millis() > inv.expiresAtMs + CLOCK_SKEW_ALLOWANCE.toMillis()) return PairingResult.Failure(PairingFailure.EXPIRED)
        if (!permission.isGranted()) return PairingResult.Failure(PairingFailure.PERMISSION_REQUIRED)

        val selfRow = db.deviceDao().getSelf() ?: return PairingResult.Failure(PairingFailure.REJECTED)
        val envelope = Envelope(
            messageId = UUID.randomUUID().toString(),
            sourceDeviceId = self.id,
            destinationDeviceId = inv.deviceId,
            sentAtMs = clock.millis(),
            body = PairRequest(inv.token, selfRow.toInfoDto().copy(host = null, port = endpoint.port.value)),
        )

        var reply: PairResponse? = null
        var usedHost: String? = null
        for (host in inv.hosts) {
            try {
                reply = transport.exchange(Endpoint(host, inv.port), inv.fingerprint, listOf(envelope)).single() as? PairResponse
                usedHost = host
                break
            } catch (_: IOException) {
                // Try the next address (e.g. Wi-Fi vs hotspot interface).
            }
        }
        val response = reply ?: return PairingResult.Failure(PairingFailure.UNREACHABLE)
        if (!response.accepted) {
            return PairingResult.Failure(if (response.reason == "expired") PairingFailure.EXPIRED else PairingFailure.REJECTED)
        }
        val inviter = response.device
        if (inviter == null || inviter.id != inv.deviceId || inviter.keyFingerprint != inv.fingerprint) {
            return PairingResult.Failure(PairingFailure.IDENTITY_MISMATCH)
        }

        val now = clock.millis()
        db.withTransaction {
            val oldPeers = db.deviceDao().getPeers().filter { it.id != inviter.id }
            val inviterRow = inviter.toPeerEntity(
                memberVersion = hlc.next(),
                pairedAt = now,
                host = usedHost,
                port = inv.port,
                lastSeenAt = now,
            )
            db.deviceDao().upsert(inviterRow)
            if (db.deviceSettingsDao().get(inviter.id) == null) db.deviceSettingsDao().upsert(defaultSettings(inviter.id))
            response.members.forEach { merger.mergeMember(it, self.id) }

            val group = response.group
            if (group != null) {
                // A phone that was alone adopts the group's settings; merging groups uses LWW.
                if (oldPeers.isEmpty()) db.groupStateDao().upsert(group.toEntity()) else merger.mergeGroup(group, self.id)
                hlc.observe(maxOf(group.activeVersion, group.preferencesVersion))
            }
            response.settings.forEach { merger.mergeSettings(it) }

            if (oldPeers.isNotEmpty()) {
                val newMembers = listOf(inviterRow.toInfoDto()) + response.members
                db.outboxDao().enqueue(
                    outboxFactory.control(oldPeers.map { it.id }, MembersBody(newMembers, emptyList())),
                )
                db.outboxDao().enqueue(
                    outboxFactory.control(newMembers.map { it.id }, MembersBody(oldPeers.map { it.toInfoDto() }, emptyList())),
                )
            }
            // Announce ourselves (battery, settings) to everyone now in the group.
            statusBodyFactory.build()?.let { body ->
                db.outboxDao().enqueue(db.deviceDao().getPeers().map { outboxFactory.statusRow(it.id, body) })
            }
        }
        links.onSuccess(inviter.id)
        syncScheduler.requestSync()
        return PairingResult.Success(inviter.name)
    }

    private fun reject(reason: String) = PairResponse(accepted = false, reason = reason)

    private fun sha256(value: String): ByteArray = MessageDigest.getInstance("SHA-256").digest(value.encodeToByteArray())

    private companion object {
        const val TOKEN_BYTES = 32
        const val MAX_FAILURES = 5
        const val SERVER_START_TIMEOUT_MS = 6_000L
        val INVITATION_TTL: Duration = Duration.ofMinutes(5)
        val CLOCK_SKEW_ALLOWANCE: Duration = Duration.ofMinutes(10)
    }
}
