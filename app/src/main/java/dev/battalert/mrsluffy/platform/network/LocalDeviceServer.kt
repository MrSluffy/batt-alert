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
package dev.battalert.mrsluffy.platform.network

import android.util.Log
import dev.battalert.mrsluffy.data.remote.IncomingMessageHandler
import dev.battalert.mrsluffy.data.remote.PeerContext
import dev.battalert.mrsluffy.data.remote.protocol.Ack
import dev.battalert.mrsluffy.data.remote.protocol.AckResult
import dev.battalert.mrsluffy.data.remote.protocol.Envelope
import dev.battalert.mrsluffy.data.remote.protocol.FrameCodec
import dev.battalert.mrsluffy.data.remote.protocol.Protocol
import dev.battalert.mrsluffy.data.remote.protocol.Reply
import dev.battalert.mrsluffy.platform.security.TlsContextFactory
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.BindException
import java.net.InetSocketAddress
import java.net.SocketException
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.SerializationException

/**
 * TLS server every phone runs while the monitoring service is up. Prefers a fixed port so cached
 * endpoints survive restarts on networks where mDNS is blocked; falls back to an ephemeral port.
 */
@Singleton
class LocalDeviceServer @Inject constructor(
    private val tls: TlsContextFactory,
    private val handler: IncomingMessageHandler,
    private val wakeLocks: WakeLocks,
) {
    @Volatile private var server: SSLServerSocket? = null
    private var acceptJob: Job? = null
    private val connections = Semaphore(MAX_CONCURRENT)

    val port: Int? get() = server?.localPort

    @Synchronized
    fun start(scope: CoroutineScope): Int {
        server?.let { return it.localPort }
        val socket = bind()
        server = socket
        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val client = try {
                    socket.accept() as SSLSocket
                } catch (e: SocketException) {
                    break // closed by stop()
                } catch (e: IOException) {
                    Log.w(TAG, "accept failed", e)
                    continue
                }
                launch {
                    if (!connections.tryAcquire()) {
                        runCatching { client.close() } // shed load instead of queuing unbounded
                        return@launch
                    }
                    try {
                        wakeLocks.withShortWakeLock("rx") { serve(client) }
                    } finally {
                        connections.release()
                    }
                }
            }
        }
        return socket.localPort
    }

    @Synchronized
    fun stop() {
        runCatching { server?.close() }
        server = null
        acceptJob?.cancel()
        acceptJob = null
    }

    private fun bind(): SSLServerSocket {
        val factory = tls.serverContext().serverSocketFactory
        fun configure(s: SSLServerSocket) = s.apply {
            needClientAuth = true
            enabledProtocols = TlsContextFactory.PROTOCOLS
            reuseAddress = true
        }
        return try {
            configure(factory.createServerSocket() as SSLServerSocket).apply { bind(InetSocketAddress(PREFERRED_PORT), BACKLOG) }
        } catch (_: BindException) {
            configure(factory.createServerSocket() as SSLServerSocket).apply { bind(InetSocketAddress(0), BACKLOG) }
        }
    }

    private suspend fun serve(client: SSLSocket) {
        client.use { socket ->
            try {
                socket.soTimeout = READ_TIMEOUT_MS
                socket.startHandshake()
                val peer = PeerContext(TlsContextFactory.peerFingerprint(socket), socket.inetAddress?.hostAddress)
                val input = DataInputStream(BufferedInputStream(socket.inputStream))
                val output = DataOutputStream(BufferedOutputStream(socket.outputStream))
                repeat(MAX_MESSAGES_PER_CONNECTION) {
                    val frame = FrameCodec.read(input) ?: return
                    val envelope = try {
                        Protocol.json.decodeFromString(Envelope.serializer(), frame)
                    } catch (e: SerializationException) {
                        reply(output, Ack("", AckResult.REJECTED, reason = "malformed"))
                        return
                    } catch (e: IllegalArgumentException) {
                        reply(output, Ack("", AckResult.REJECTED, reason = "malformed"))
                        return
                    }
                    reply(output, handler.handle(peer, envelope))
                }
            } catch (e: IOException) {
                // Covers TLS failures (wrong/missing client cert), timeouts and resets. Never log secrets.
                Log.i(TAG, "Connection ended: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun reply(output: DataOutputStream, reply: Reply) =
        FrameCodec.write(output, Protocol.json.encodeToString(Reply.serializer(), reply))

    private companion object {
        const val TAG = "BattAlertServer"
        const val PREFERRED_PORT = 48231
        const val BACKLOG = 16
        const val MAX_CONCURRENT = 8
        const val MAX_MESSAGES_PER_CONNECTION = 256
        const val READ_TIMEOUT_MS = 15_000
    }
}
