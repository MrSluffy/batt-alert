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

import dev.battalert.mrsluffy.domain.connection.ConnectionStateResolver
import dev.battalert.mrsluffy.domain.connection.PeerLink
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** In-memory link facts per peer. Lost on process death by design; it describes the live session. */
@Singleton
class PeerLinkTracker @Inject constructor(private val clock: Clock) {
    private val _links = MutableStateFlow<Map<String, PeerLink>>(emptyMap())
    val links: StateFlow<Map<String, PeerLink>> = _links.asStateFlow()

    fun onAttempt(id: String) = edit(id) { it.copy(connecting = true) }
    fun onSuccess(id: String) = edit(id) { it.copy(connecting = false, lastSuccessAtMs = clock.millis()) }
    fun onFailure(id: String) = edit(id) { it.copy(connecting = false, lastFailureAtMs = clock.millis()) }
    fun onDiscovered(id: String, atMs: Long) = edit(id) { it.copy(discoveredAtMs = atMs) }

    /** Peer said goodbye (DEVICE_OFFLINE): treat as unreachable until it talks again. */
    fun onPeerOffline(id: String) = edit(id) { it.copy(connecting = false, lastFailureAtMs = clock.millis(), discoveredAtMs = null) }

    fun forget(id: String) = _links.update { it - id }

    fun onlinePeerIds(): Set<String> {
        val now = clock.millis()
        return _links.value.filterValues { ConnectionStateResolver.isOnline(it, now) }.keys
    }

    private inline fun edit(id: String, crossinline f: (PeerLink) -> PeerLink) = _links.update { it + (id to f(it[id] ?: PeerLink())) }
}
