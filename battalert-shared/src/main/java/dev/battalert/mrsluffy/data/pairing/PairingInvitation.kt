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
package dev.battalert.mrsluffy.data.pairing

import dev.battalert.mrsluffy.data.remote.protocol.Protocol
import dev.battalert.mrsluffy.domain.model.DeviceIdentifiers
import java.util.Base64
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Contents of the pairing QR code. Contains the inviter's key fingerprint so the joiner can pin
 * it (no MITM on the LAN), a single-use 256-bit token, and where to connect.
 * The QR is a secret for its 5-minute lifetime; it is only shown on screen, never logged or stored.
 */
@Serializable
data class PairingInvitation(
    @SerialName("v") val version: Int = Protocol.VERSION,
    @SerialName("i") val deviceId: String,
    @SerialName("n") val deviceName: String,
    @SerialName("f") val fingerprint: String,
    @SerialName("h") val hosts: List<String>,
    @SerialName("p") val port: Int,
    @SerialName("t") val token: String,
    @SerialName("e") val expiresAtMs: Long,
)

object PairingCodec {
    private const val PREFIX = "battalert://pair?i="
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()
    private val IPV4 = Regex("^(\\d{1,3})(\\.\\d{1,3}){3}$")

    fun encode(invitation: PairingInvitation): String =
        PREFIX + encoder.encodeToString(Protocol.json.encodeToString(PairingInvitation.serializer(), invitation).encodeToByteArray())

    /** Strict validation: anything malformed returns null. */
    fun decode(text: String): PairingInvitation? {
        if (!text.startsWith(PREFIX) || text.length > 2048) return null
        val invitation = runCatching {
            val json = decoder.decode(text.removePrefix(PREFIX)).decodeToString()
            Protocol.json.decodeFromString(PairingInvitation.serializer(), json)
        }.getOrNull() ?: return null
        val valid = invitation.version >= 1 &&
            DeviceIdentifiers.isDeviceId(invitation.deviceId) &&
            DeviceIdentifiers.isKeyFingerprint(invitation.fingerprint) &&
            invitation.port in 1..65535 &&
            invitation.hosts.isNotEmpty() && invitation.hosts.size <= 8 &&
            invitation.hosts.all { IPV4.matches(it) && it.split('.').all { o -> o.toInt() in 0..255 } } &&
            invitation.token.length in 32..64 &&
            invitation.deviceName.length <= 64
        return invitation.takeIf { valid }
    }
}
