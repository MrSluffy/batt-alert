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
package dev.battalert.mrsluffy.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceIdentifiersTest {
    @Test fun `device ids must be uuid shaped`() {
        assertTrue(DeviceIdentifiers.isDeviceId("123e4567-e89b-12d3-a456-426614174000"))
        assertFalse(DeviceIdentifiers.isDeviceId(null))
        assertFalse(DeviceIdentifiers.isDeviceId("123e4567"))
        assertFalse(DeviceIdentifiers.isDeviceId("../../etc/passwd-0000-0000-000000000000"))
    }

    @Test fun `fingerprints must be 64 lower-case hex chars`() {
        assertTrue(DeviceIdentifiers.isKeyFingerprint("ab".repeat(32)))
        assertFalse(DeviceIdentifiers.isKeyFingerprint("AB".repeat(32)))
        assertFalse(DeviceIdentifiers.isKeyFingerprint("ab".repeat(31)))
        assertFalse(DeviceIdentifiers.isKeyFingerprint(null))
    }
}
