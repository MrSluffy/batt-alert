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

import dev.battalert.mrsluffy.data.remote.Endpoint
import dev.battalert.mrsluffy.data.remote.LocalEventTransport
import dev.battalert.mrsluffy.data.remote.protocol.Envelope
import dev.battalert.mrsluffy.data.remote.protocol.FrameCodec
import dev.battalert.mrsluffy.data.remote.protocol.Protocol
import dev.battalert.mrsluffy.data.remote.protocol.ProtocolException
import dev.battalert.mrsluffy.data.remote.protocol.Reply
import dev.battalert.mrsluffy.platform.security.TlsContextFactory
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import javax.inject.Inject
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

class TlsTcpTransport @Inject constructor(private val tls: TlsContextFactory, private val network: LocalNetworkMonitor) :
    LocalEventTransport {

    override suspend fun exchange(endpoint: Endpoint, expectedFingerprint: String, envelopes: List<Envelope>): List<Reply> =
        withContext(Dispatchers.IO) {
            val address = parseLiteral(endpoint.host)
            val plain = network.socketFactoryFor(address).createSocket()
            try {
                plain.connect(InetSocketAddress(address, endpoint.port), CONNECT_TIMEOUT_MS)
                val ssl = tls.clientContext(expectedFingerprint).socketFactory
                    .createSocket(plain, endpoint.host, endpoint.port, true) as SSLSocket
                ssl.use { socket ->
                    socket.enabledProtocols = TlsContextFactory.PROTOCOLS
                    socket.soTimeout = READ_TIMEOUT_MS
                    socket.startHandshake()
                    val input = DataInputStream(BufferedInputStream(socket.inputStream))
                    val output = DataOutputStream(BufferedOutputStream(socket.outputStream))
                    envelopes.map { env ->
                        FrameCodec.write(output, Protocol.json.encodeToString(Envelope.serializer(), env))
                        val frame = FrameCodec.read(input) ?: throw ProtocolException("Peer closed before replying")
                        try {
                            Protocol.json.decodeFromString(Reply.serializer(), frame)
                        } catch (e: SerializationException) {
                            throw ProtocolException("Malformed reply: ${e.message}")
                        } catch (e: IllegalArgumentException) {
                            throw ProtocolException("Malformed reply: ${e.message}")
                        }
                    }
                }
            } catch (e: IOException) {
                runCatching { plain.close() }
                throw e
            }
        }

    /** Only IP literals are accepted; this never triggers a DNS lookup. */
    private fun parseLiteral(host: String): InetAddress {
        val looksLikeIp = host.all { it.isDigit() || it == '.' } || host.contains(':')
        if (!looksLikeIp) throw IOException("Not an IP literal")
        return InetAddress.getByName(host)
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 5_000
        const val READ_TIMEOUT_MS = 15_000
    }
}
