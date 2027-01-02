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
package dev.battalert.mrsluffy

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.battalert.mrsluffy.data.remote.Endpoint
import dev.battalert.mrsluffy.data.remote.IncomingMessageHandler
import dev.battalert.mrsluffy.data.remote.PeerContext
import dev.battalert.mrsluffy.data.remote.protocol.Ack
import dev.battalert.mrsluffy.data.remote.protocol.AckResult
import dev.battalert.mrsluffy.data.remote.protocol.Envelope
import dev.battalert.mrsluffy.data.remote.protocol.OfflineBody
import dev.battalert.mrsluffy.data.remote.protocol.Reply
import dev.battalert.mrsluffy.platform.network.LocalDeviceServer
import dev.battalert.mrsluffy.platform.network.LocalNetworkMonitor
import dev.battalert.mrsluffy.platform.network.TlsTcpTransport
import dev.battalert.mrsluffy.platform.network.WakeLocks
import dev.battalert.mrsluffy.platform.security.IdentityKeyManager
import dev.battalert.mrsluffy.platform.security.TlsContextFactory
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real mutual TLS 1.3 over loopback using the Android Keystore identity: verifies the Keystore
 * key works for both TLS roles, key pinning, and that the server sees the client's fingerprint.
 */
@RunWith(AndroidJUnit4::class)
class TlsLoopbackTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val identity = IdentityKeyManager()
    private val tls = TlsContextFactory(identity)
    private val seen = CopyOnWriteArrayList<PeerContext>()
    private val handler = object : IncomingMessageHandler {
        override suspend fun handle(peer: PeerContext, envelope: Envelope): Reply {
            seen += peer
            return Ack(envelope.messageId, AckResult.ACCEPTED)
        }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var server: LocalDeviceServer
    private var port = 0

    @Before fun setUp() {
        server = LocalDeviceServer(tls, handler, WakeLocks(context))
        port = server.start(scope)
    }

    @After fun tearDown() {
        server.stop()
        scope.cancel()
    }

    private fun envelope(id: String) =
        Envelope(messageId = id, sourceDeviceId = "a", destinationDeviceId = "b", sentAtMs = 1, body = OfflineBody)

    @Test fun pinnedHandshakeSucceedsAndServerSeesClientKey() = runBlocking {
        val transport = TlsTcpTransport(tls, LocalNetworkMonitor(context))
        val replies = transport.exchange(Endpoint("127.0.0.1", port), identity.fingerprint(), listOf(envelope("m1"), envelope("m2")))
        assertEquals(listOf("m1", "m2"), replies.map { (it as Ack).messageId })
        assertEquals(2, seen.size)
        assertEquals(identity.fingerprint(), seen.first().fingerprint)
    }

    @Test fun wrongPinIsRejectedBeforeAnyMessageIsSent() = runBlocking {
        val transport = TlsTcpTransport(tls, LocalNetworkMonitor(context))
        try {
            transport.exchange(Endpoint("127.0.0.1", port), "0".repeat(64), listOf(envelope("x")))
            fail("Expected handshake failure")
        } catch (_: IOException) {
            // SSLHandshakeException from the pinned trust manager
        }
        assertTrue(seen.none { it.fingerprint.isEmpty() })
        assertEquals(0, seen.size)
    }
}
