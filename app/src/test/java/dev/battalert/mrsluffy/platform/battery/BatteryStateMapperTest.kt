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
package dev.battalert.mrsluffy.platform.battery

import android.os.BatteryManager
import dev.battalert.mrsluffy.domain.model.ChargingSource
import dev.battalert.mrsluffy.domain.model.ChargingStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryStateMapperTest {
    @Test fun `percentage scales and rounds`() {
        assertEquals(42, BatteryStateMapper.percentage(42, 100))
        assertEquals(50, BatteryStateMapper.percentage(128, 256))
        assertEquals(100, BatteryStateMapper.percentage(255, 255))
    }

    @Test fun `invalid level or scale yields null`() {
        assertNull(BatteryStateMapper.percentage(-1, 100))
        assertNull(BatteryStateMapper.percentage(50, 0))
    }

    @Test fun `plugged flags map to sources`() {
        assertEquals(ChargingSource.NONE, BatteryStateMapper.source(0))
        assertEquals(ChargingSource.AC, BatteryStateMapper.source(BatteryManager.BATTERY_PLUGGED_AC))
        assertEquals(ChargingSource.WIRELESS, BatteryStateMapper.source(BatteryManager.BATTERY_PLUGGED_WIRELESS))
    }

    @Test fun `status codes map`() {
        assertEquals(ChargingStatus.FULL, BatteryStateMapper.status(BatteryManager.BATTERY_STATUS_FULL))
        assertEquals(ChargingStatus.UNKNOWN, BatteryStateMapper.status(-7))
    }
}
