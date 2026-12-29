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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionStateResolverTest {
    private val now = 10_000_000L

    private fun resolve(link: PeerLink?, lan: Boolean = true, perm: Boolean = true) = ConnectionStateResolver.resolve(link, now, lan, perm)

    @Test fun `permission and lan take precedence`() {
        assertEquals(ConnectionState.PERMISSION_REQUIRED, resolve(PeerLink(lastSuccessAtMs = now), perm = false))
        assertEquals(ConnectionState.OFFLINE, resolve(PeerLink(lastSuccessAtMs = now), lan = false))
    }

    @Test fun `recent success is connected, old success is disconnected`() {
        assertEquals(ConnectionState.CONNECTED, resolve(PeerLink(lastSuccessAtMs = now - 60_000)))
        assertEquals(ConnectionState.DISCONNECTED, resolve(PeerLink(lastSuccessAtMs = now - 3_600_000)))
    }

    @Test fun `failure after success is disconnected`() {
        assertEquals(ConnectionState.DISCONNECTED, resolve(PeerLink(lastSuccessAtMs = now - 60_000, lastFailureAtMs = now - 1_000)))
    }

    @Test fun `in-flight attempt is connecting`() {
        assertEquals(ConnectionState.CONNECTING, resolve(PeerLink(connecting = true)))
    }

    @Test fun `mdns sighting counts as online for fallback`() {
        assertTrue(ConnectionStateResolver.isOnline(PeerLink(discoveredAtMs = now - 1_000), now))
        assertFalse(ConnectionStateResolver.isOnline(PeerLink(discoveredAtMs = now - 1_000, lastFailureAtMs = now), now))
        assertFalse(ConnectionStateResolver.isOnline(null, now))
    }
}
