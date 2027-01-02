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
package dev.battalert.mrsluffy.data.mapper

import dev.battalert.mrsluffy.data.local.db.DeviceEntity
import dev.battalert.mrsluffy.data.remote.protocol.DeviceInfoDto
import dev.battalert.mrsluffy.domain.model.FieldLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PeerEntityMapperTest {
    private val info = DeviceInfoDto(
        id = "123e4567-e89b-12d3-a456-426614174000",
        name = "Phone B",
        nameVersion = 3,
        manufacturer = "Google",
        model = "Pixel",
        androidVersion = "15",
        keyFingerprint = "ab".repeat(32),
        memberVersion = 7,
        host = "192.168.1.9",
        port = 48231,
    )

    @Test fun `new peer has no battery and uses its endpoint hint`() {
        val row = info.toPeerEntity(memberVersion = 7, pairedAt = 100)
        assertEquals(false, row.isSelf)
        assertNull(row.batteryPercentage)
        assertEquals("UNKNOWN", row.chargingStatus)
        assertEquals("192.168.1.9", row.lastHost)
        assertEquals(48231, row.lastPort)
        assertEquals(100, row.pairedAt)
        assertEquals(7, row.memberVersion)
    }

    @Test fun `known peer keeps battery, contact time, pairing time and working endpoint`() {
        val existing = DeviceEntity(
            id = info.id, name = "old", isSelf = false, pairedAt = 5, batteryPercentage = 80, pluggedIn = true,
            batteryObservedAt = 9, batteryUpdatedAt = 10, lastSeenAt = 11, lastHost = "10.0.0.2", lastPort = 5000,
        )
        val row = info.toPeerEntity(memberVersion = 8, pairedAt = 100, existing = existing)
        assertEquals(80, row.batteryPercentage)
        assertEquals(true, row.pluggedIn)
        assertEquals(11L, row.lastSeenAt)
        assertEquals(5L, row.pairedAt)
        assertEquals("10.0.0.2", row.lastHost)
        assertEquals(5000, row.lastPort)
        assertEquals("Phone B", row.name)
        assertEquals(8, row.memberVersion)
    }

    @Test fun `explicit endpoint wins over hints`() {
        val row = info.toPeerEntity(memberVersion = 1, pairedAt = 1, host = "172.20.0.5", port = 6000, lastSeenAt = 42)
        assertEquals("172.20.0.5", row.lastHost)
        assertEquals(6000, row.lastPort)
        assertEquals(42L, row.lastSeenAt)
    }

    @Test fun `peer text is clamped and blank name falls back to model`() {
        val noisy = info.copy(name = "   ", model = "M".repeat(200), manufacturer = "X".repeat(200))
        val row = noisy.toPeerEntity(memberVersion = 1, pairedAt = 1)
        assertEquals(FieldLimits.DEVICE_NAME, row.name.length)
        assertEquals(FieldLimits.HARDWARE_FIELD, row.model.length)
        assertEquals(FieldLimits.HARDWARE_FIELD, row.manufacturer.length)
    }

    @Test fun `out of range port hint is dropped`() {
        assertNull(info.copy(port = 0).toPeerEntity(1, 1).lastPort)
        assertNull(info.copy(port = 70_000).toPeerEntity(1, 1).lastPort)
        assertNull(null.validPortOrNull())
        assertEquals(1, 1.validPortOrNull())
    }
}
