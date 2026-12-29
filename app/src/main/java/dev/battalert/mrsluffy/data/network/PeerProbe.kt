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
package dev.battalert.mrsluffy.data.network

import dev.battalert.mrsluffy.data.local.db.BattAlertDatabase
import dev.battalert.mrsluffy.data.local.db.DeviceEntity
import dev.battalert.mrsluffy.data.remote.Endpoint
import dev.battalert.mrsluffy.data.remote.LocalEventTransport
import dev.battalert.mrsluffy.data.remote.protocol.Envelope
import dev.battalert.mrsluffy.data.remote.protocol.PingBody
import dev.battalert.mrsluffy.data.remote.protocol.Pong
import dev.battalert.mrsluffy.data.remote.protocol.Reply
import dev.battalert.mrsluffy.data.sync.PeerMessageHandler
import dev.battalert.mrsluffy.data.sync.StatusBodyFactory
import dev.battalert.mrsluffy.domain.repository.DeviceRepository
import dev.battalert.mrsluffy.domain.repository.PeerCheckResult
import dev.battalert.mrsluffy.domain.repository.SyncScheduler
import dev.battalert.mrsluffy.platform.network.LocalDeviceDiscovery
import dev.battalert.mrsluffy.platform.network.LocalNetworkMonitor
import dev.battalert.mrsluffy.platform.network.LocalNetworkPermission
import dev.battalert.mrsluffy.platform.network.WakeLocks
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * User-initiated connectivity check: a real authenticated round trip (PING/PONG) to a peer.
 * Both phones exchange their current status, so a successful check also refreshes the battery
 * shown on each side, and anything queued for the peer is flushed immediately.
 */
@Singleton
class PeerProbe @Inject constructor(
    private val db: BattAlertDatabase,
    private val transport: LocalEventTransport,
    private val endpoints: EndpointResolver,
    private val discovery: LocalDeviceDiscovery,
    private val monitor: LocalNetworkMonitor,
    private val permission: LocalNetworkPermission,
    private val links: PeerLinkTracker,
    private val handler: PeerMessageHandler,
    private val statusBodyFactory: StatusBodyFactory,
    private val deviceRepository: DeviceRepository,
    private val syncScheduler: SyncScheduler,
    private val wakeLocks: WakeLocks,
    private val clock: Clock,
) {
    // One check per peer at a time; repeated taps join the running check's outcome.
    private val locks = mutableMapOf<String, Mutex>()

    suspend fun check(deviceId: String): PeerCheckResult = lockFor(deviceId).withLock {
        if (!permission.isGranted()) return PeerCheckResult.PERMISSION_REQUIRED
        monitor.refresh()
        if (!monitor.state.value.available) return PeerCheckResult.NO_LOCAL_NETWORK
        val device = db.deviceDao().get(deviceId)?.takeIf { it.removedVersion == null && !it.isSelf }
            ?: return PeerCheckResult.NOT_PAIRED
        val fingerprint = device.keyFingerprint ?: return PeerCheckResult.NOT_PAIRED

        links.onAttempt(deviceId)
        var reached = tryEndpoints(device, fingerprint, endpoints.candidates(device))
        if (!reached) {
            // Address may have changed (DHCP, router restart): look it up again, then retry.
            withTimeoutOrNull(DISCOVERY_WINDOW.toMillis() + 2_000) { discovery.discover(DISCOVERY_WINDOW) }
            val fresh = db.deviceDao().get(deviceId) ?: device
            reached = tryEndpoints(fresh, fingerprint, endpoints.candidates(fresh))
        }
        if (reached) {
            links.onSuccess(deviceId)
            db.outboxDao().resetBackoffFor(deviceId, clock.millis())
            syncScheduler.requestSync()
            PeerCheckResult.REACHABLE
        } else {
            links.onFailure(deviceId)
            PeerCheckResult.UNREACHABLE
        }
    }

    /** Checks peers in parallel. With [onlyUnconfirmed], skips peers that talked to us recently. */
    suspend fun checkAll(onlyUnconfirmed: Boolean): Map<String, PeerCheckResult> = coroutineScope {
        val online = if (onlyUnconfirmed) links.onlinePeerIds() else emptySet()
        db.deviceDao().getPeers()
            .filter { it.id !in online }
            .map { peer -> async { peer.id to check(peer.id) } }
            .awaitAll()
            .toMap()
    }

    private suspend fun tryEndpoints(device: DeviceEntity, fingerprint: String, candidates: List<Endpoint>): Boolean {
        if (candidates.isEmpty()) return false
        val self = deviceRepository.ensureSelf()
        val status = statusBodyFactory.build() ?: return false
        val ping = Envelope(
            messageId = UUID.randomUUID().toString(),
            sourceDeviceId = self.id,
            destinationDeviceId = device.id,
            sentAtMs = clock.millis(),
            body = PingBody(status),
        )
        for (endpoint in candidates) {
            val reply: Reply = try {
                wakeLocks.withShortWakeLock("ping") { transport.exchange(endpoint, fingerprint, listOf(ping)) }.single()
            } catch (_: IOException) {
                continue
            }
            // The pinned TLS handshake already proved it is that phone. Any reply counts as
            // reachable, including a REJECTED ack from a peer running an older version.
            db.deviceDao().updateEndpoint(device.id, endpoint.host, endpoint.port)
            db.deviceDao().markSeen(device.id, clock.millis(), null, null)
            (reply as? Pong)?.status?.let { handler.applyPongStatus(device.id, it, endpoint.host) }
            return true
        }
        return false
    }

    @Synchronized
    private fun lockFor(id: String): Mutex = locks.getOrPut(id) { Mutex() }

    private companion object {
        val DISCOVERY_WINDOW: Duration = Duration.ofSeconds(8)
    }
}
