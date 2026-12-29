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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairingCodecTest {
    private val valid = PairingInvitation(
        deviceId = "123e4567-e89b-12d3-a456-426614174000",
        deviceName = "Pixel",
        fingerprint = "ab".repeat(32),
        hosts = listOf("192.168.1.20", "192.168.43.1"),
        port = 48231,
        token = "x".repeat(43),
        expiresAtMs = 1_000,
    )

    @Test fun `round trip`() = assertEquals(valid, PairingCodec.decode(PairingCodec.encode(valid)))

    @Test fun `foreign or garbage qr codes are rejected`() {
        assertNull(PairingCodec.decode("https://example.com"))
        assertNull(PairingCodec.decode("battalert://pair?i=!!!"))
    }

    @Test fun `hostnames and bad octets are rejected`() {
        assertNull(PairingCodec.decode(PairingCodec.encode(valid.copy(hosts = listOf("evil.example")))))
        assertNull(PairingCodec.decode(PairingCodec.encode(valid.copy(hosts = listOf("300.1.1.1")))))
    }

    @Test fun `bad fingerprint or short token rejected`() {
        assertNull(PairingCodec.decode(PairingCodec.encode(valid.copy(fingerprint = "zz"))))
        assertNull(PairingCodec.decode(PairingCodec.encode(valid.copy(token = "short"))))
    }
}
