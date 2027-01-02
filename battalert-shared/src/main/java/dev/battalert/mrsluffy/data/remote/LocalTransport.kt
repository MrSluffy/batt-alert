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
package dev.battalert.mrsluffy.data.remote

import dev.battalert.mrsluffy.data.remote.protocol.Envelope
import dev.battalert.mrsluffy.data.remote.protocol.Reply

data class Endpoint(val host: String, val port: Int)

/** The authenticated identity of an inbound peer, from its TLS key, plus where it connected from. */
data class PeerContext(val fingerprint: String, val remoteHost: String?)

/**
 * Transport abstraction. The TLS/TCP LAN implementation is the only one today; Wi-Fi Direct or
 * Nearby Connections could implement the same contract later without touching sync or routing.
 */
interface LocalEventTransport {
    /**
     * Opens one session to [endpoint], verifies the peer holds [expectedFingerprint]'s key, then
     * sends [envelopes] in order and returns one reply per envelope.
     * @throws java.io.IOException on any connection, TLS or protocol failure.
     */
    suspend fun exchange(endpoint: Endpoint, expectedFingerprint: String, envelopes: List<Envelope>): List<Reply>
}

/** Server-side application handler for authenticated inbound messages. */
interface IncomingMessageHandler {
    suspend fun handle(peer: PeerContext, envelope: Envelope): Reply
}
