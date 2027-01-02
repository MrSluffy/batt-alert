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

import dev.battalert.mrsluffy.common.tickerFlow
import dev.battalert.mrsluffy.domain.connection.ConnectionStateResolver
import dev.battalert.mrsluffy.domain.model.ConnectionState
import dev.battalert.mrsluffy.domain.repository.ConnectivityRepository
import dev.battalert.mrsluffy.domain.repository.LanStatus
import dev.battalert.mrsluffy.domain.repository.PeerCheckResult
import dev.battalert.mrsluffy.platform.network.LocalNetworkMonitor
import dev.battalert.mrsluffy.platform.network.LocalNetworkPermission
import java.time.Clock
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class DefaultConnectivityRepository @Inject constructor(
    private val links: PeerLinkTracker,
    private val monitor: LocalNetworkMonitor,
    private val permission: LocalNetworkPermission,
    private val endpoint: LocalEndpointState,
    private val lanNode: Provider<LanNode>,
    private val probe: Provider<PeerProbe>,
    private val clock: Clock,
) : ConnectivityRepository {

    /** Only runs while a screen collects it (WhileSubscribed), to age "connected" into "disconnected". */
    private val uiTicker: Flow<Unit> = tickerFlow(UI_REFRESH_MS)

    override fun observePeerConnections(): Flow<Map<String, ConnectionState>> =
        combine(links.links, monitor.state, uiTicker) { map, lan, _ ->
            val now = clock.millis()
            val granted = permission.isGranted()
            map.mapValues { (_, link) -> ConnectionStateResolver.resolve(link, now, lan.available, granted) }
                .withDefault { ConnectionStateResolver.resolve(null, now, lan.available, granted) }
        }

    override fun observeLanStatus(): Flow<LanStatus> = combine(monitor.state, endpoint.port, uiTicker) { lan, port, _ ->
        LanStatus(
            available = lan.available,
            localAddresses = lan.localAddresses,
            localNetworkPermissionRequired = permission.isRequired,
            localNetworkPermissionGranted = permission.isGranted(),
            serverRunning = port != null,
        )
    }

    override fun requestDiscovery() {
        monitor.refresh()
        lanNode.get().requestDiscovery()
    }

    override suspend fun checkPeer(deviceId: String): PeerCheckResult = probe.get().check(deviceId)

    override suspend fun checkAllPeers(onlyUnconfirmed: Boolean): Map<String, PeerCheckResult> = probe.get().checkAll(onlyUnconfirmed)

    private companion object {
        const val UI_REFRESH_MS = 30_000L
    }
}
