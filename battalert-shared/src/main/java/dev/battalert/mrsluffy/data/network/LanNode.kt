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

import android.util.Log
import dev.battalert.mrsluffy.data.local.db.BattAlertDatabase
import dev.battalert.mrsluffy.data.remote.Endpoint
import dev.battalert.mrsluffy.data.remote.LocalEventTransport
import dev.battalert.mrsluffy.data.remote.protocol.Envelope
import dev.battalert.mrsluffy.data.remote.protocol.OfflineBody
import dev.battalert.mrsluffy.data.sync.DefaultSyncScheduler
import dev.battalert.mrsluffy.data.sync.OutboxFactory
import dev.battalert.mrsluffy.data.sync.OutboxProcessor
import dev.battalert.mrsluffy.data.sync.StatusBodyFactory
import dev.battalert.mrsluffy.data.sync.enqueue
import dev.battalert.mrsluffy.di.ApplicationScope
import dev.battalert.mrsluffy.domain.repository.DeviceRepository
import dev.battalert.mrsluffy.platform.network.LocalDeviceDiscovery
import dev.battalert.mrsluffy.platform.network.LocalDeviceServer
import dev.battalert.mrsluffy.platform.network.LocalNetworkMonitor
import dev.battalert.mrsluffy.platform.network.LocalNetworkPermission
import dev.battalert.mrsluffy.service.LocalNetworkHost
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * This phone's presence on the LAN while the monitoring service runs: TLS server, mDNS
 * advertisement, network-change handling, and the outbox delivery loop. Event-driven: the loop
 * sleeps until there is something to send or a retry is due; with nothing pending it waits
 * indefinitely (no polling).
 */
@Singleton
class LanNode @Inject constructor(
    private val server: LocalDeviceServer,
    private val discovery: LocalDeviceDiscovery,
    private val monitor: LocalNetworkMonitor,
    private val permission: LocalNetworkPermission,
    private val endpointState: LocalEndpointState,
    private val processor: OutboxProcessor,
    private val scheduler: DefaultSyncScheduler,
    private val deviceRepository: DeviceRepository,
    private val db: BattAlertDatabase,
    private val outboxFactory: OutboxFactory,
    private val statusBodyFactory: StatusBodyFactory,
    private val links: PeerLinkTracker,
    private val transport: LocalEventTransport,
    private val clock: Clock,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : LocalNetworkHost {

    private var job: Job? = null

    @Volatile private var lastDiscoveryAtMs = 0L

    @Synchronized
    override fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        job = scope.launch {
            monitor.start()
            if (!permission.isGranted()) {
                Log.i(TAG, "Local network permission missing; LAN features paused")
                return@launch
            }
            val self = deviceRepository.ensureSelf()
            val port = try {
                server.start(this)
            } catch (e: IOException) {
                Log.w(TAG, "Server failed to start", e)
                return@launch
            }
            endpointState.set(port)

            launch {
                monitor.state.map { it.available to it.localAddresses }.distinctUntilChanged().collect { (available, _) ->
                    if (available) {
                        discovery.advertise(self.id, port)
                        announceOnline()
                        // Connectivity is back or changed: retry immediately instead of waiting out backoff.
                        db.outboxDao().resetBackoff(clock.millis())
                        scheduler.requestSync()
                        launch { runDiscoveryWindow(force = true) }
                    } else {
                        discovery.stopAdvertising()
                    }
                }
            }
            launch {
                discovery.endpoints.collect { endpoints ->
                    val now = clock.millis()
                    var any = false
                    endpoints.values.forEach {
                        links.onDiscovered(it.deviceId, it.discoveredAtMs)
                        if (db.outboxDao().resetBackoffFor(it.deviceId, now) > 0) any = true
                    }
                    if (any) scheduler.requestSync()
                }
            }
            launch { syncLoop() }
        }
    }

    @Synchronized
    override fun stop() {
        job?.cancel()
        job = null
        val port = endpointState.port.value
        endpointState.set(null)
        discovery.stopAdvertising()
        server.stop()
        monitor.stop()
        if (port != null) appScope.launch { sayGoodbye() }
    }

    /** Called by UI (pairing/devices screens) to refresh addresses on demand. */
    fun requestDiscovery() {
        appScope.launch { runDiscoveryWindow(force = false) }
    }

    private suspend fun CoroutineScope.syncLoop() {
        while (isActive) {
            val result = processor.runOnce()
            if (result.needsDiscovery) launch { runDiscoveryWindow(force = false) }
            val wait = result.nextAttemptAtMs?.let { (it - clock.millis()).coerceIn(0, MAX_SLEEP.toMillis()) }
            scheduler.awaitRequest(wait)
        }
    }

    private suspend fun runDiscoveryWindow(force: Boolean) {
        val now = clock.millis()
        if (!force && now - lastDiscoveryAtMs < DISCOVERY_THROTTLE.toMillis()) return
        lastDiscoveryAtMs = now
        discovery.discover(DISCOVERY_WINDOW)
    }

    /** DEVICE_ONLINE: coalesced status (battery + anti-entropy) to every peer. */
    private suspend fun announceOnline() {
        val body = statusBodyFactory.build() ?: return
        val peers = db.deviceDao().getPeers()
        db.outboxDao().enqueue(peers.map { outboxFactory.statusRow(it.id, body) })
    }

    /** DEVICE_OFFLINE: best effort, not queued; peers fall back to timeouts if it is lost. */
    private suspend fun sayGoodbye() {
        val self = runCatching { deviceRepository.ensureSelf() }.getOrNull() ?: return
        val online = links.onlinePeerIds()
        db.deviceDao().getPeers().filter { it.id in online }.forEach { peer ->
            val fp = peer.keyFingerprint ?: return@forEach
            val host = peer.lastHost ?: return@forEach
            val port = peer.lastPort ?: return@forEach
            withTimeoutOrNull(GOODBYE_TIMEOUT_MS) {
                runCatching {
                    transport.exchange(
                        Endpoint(host, port),
                        fp,
                        listOf(
                            Envelope(
                                messageId = UUID.randomUUID().toString(),
                                sourceDeviceId = self.id,
                                destinationDeviceId = peer.id,
                                sentAtMs = clock.millis(),
                                body = OfflineBody,
                            ),
                        ),
                    )
                }
            }
        }
    }

    private companion object {
        const val TAG = "BattAlertLan"
        const val GOODBYE_TIMEOUT_MS = 3_000L
        val DISCOVERY_WINDOW: Duration = Duration.ofSeconds(15)
        val DISCOVERY_THROTTLE: Duration = Duration.ofMinutes(2)
        val MAX_SLEEP: Duration = Duration.ofMinutes(15)
    }
}
