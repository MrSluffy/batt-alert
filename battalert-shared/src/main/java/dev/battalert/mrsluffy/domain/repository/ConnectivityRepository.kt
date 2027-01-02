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

import dev.battalert.mrsluffy.domain.model.ConnectionState
import kotlinx.coroutines.flow.Flow

data class LanStatus(
    val available: Boolean,
    val localAddresses: List<String>,
    val localNetworkPermissionRequired: Boolean,
    val localNetworkPermissionGranted: Boolean,
    val serverRunning: Boolean,
)

enum class PeerCheckResult { REACHABLE, UNREACHABLE, NO_LOCAL_NETWORK, PERMISSION_REQUIRED, NOT_PAIRED }

interface ConnectivityRepository {
    /** Connection state per peer id, re-evaluated periodically while collected (for time-based states). */
    fun observePeerConnections(): Flow<Map<String, ConnectionState>>
    fun observeLanStatus(): Flow<LanStatus>
    fun requestDiscovery()

    /** Pings one peer now (authenticated round trip, with rediscovery if its address changed). */
    suspend fun checkPeer(deviceId: String): PeerCheckResult

    /** Pings peers in parallel; [onlyUnconfirmed] skips peers that were reachable in the last few minutes. */
    suspend fun checkAllPeers(onlyUnconfirmed: Boolean = false): Map<String, PeerCheckResult>
}
