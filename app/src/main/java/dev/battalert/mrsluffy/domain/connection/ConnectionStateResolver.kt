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
package dev.battalert.mrsluffy.domain.connection

import dev.battalert.mrsluffy.domain.model.ConnectionState
import java.time.Duration

/** Raw link facts for one peer, all on the local clock. */
data class PeerLink(
    val lastSuccessAtMs: Long? = null,
    val lastFailureAtMs: Long? = null,
    val connecting: Boolean = false,
    val discoveredAtMs: Long? = null,
)

/**
 * BattAlert uses short-lived connections, so "connected" means "an authenticated exchange
 * happened recently", not "a socket is open". Pure so the UI can re-evaluate it on a ticker.
 */
object ConnectionStateResolver {
    val ONLINE_WINDOW: Duration = Duration.ofMinutes(5)

    fun resolve(link: PeerLink?, nowMs: Long, lanAvailable: Boolean, permissionGranted: Boolean): ConnectionState {
        if (!permissionGranted) return ConnectionState.PERMISSION_REQUIRED
        if (!lanAvailable) return ConnectionState.OFFLINE
        if (link == null) return ConnectionState.DISCONNECTED
        if (link.connecting) return ConnectionState.CONNECTING
        val success = link.lastSuccessAtMs
        val failure = link.lastFailureAtMs
        val recentSuccess = success != null && nowMs - success <= ONLINE_WINDOW.toMillis()
        val failedSince = failure != null && (success == null || failure > success)
        return if (recentSuccess && !failedSince) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED
    }

    /** Reachable now or very likely reachable (recent success or recent mDNS sighting). */
    fun isOnline(link: PeerLink?, nowMs: Long): Boolean {
        link ?: return false
        val window = ONLINE_WINDOW.toMillis()
        val success = link.lastSuccessAtMs
        val failure = link.lastFailureAtMs
        val recentSuccess = success != null && nowMs - success <= window && (failure == null || failure <= success)
        val recentSighting = link.discoveredAtMs != null && nowMs - link.discoveredAtMs <= window &&
            (failure == null || failure <= link.discoveredAtMs)
        return recentSuccess || recentSighting
    }
}
