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
package dev.battalert.mrsluffy.domain.notification

import dev.battalert.mrsluffy.domain.model.BatteryEventType
import dev.battalert.mrsluffy.domain.model.DeviceSettings
import dev.battalert.mrsluffy.domain.model.NotificationOutcome
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlertDecisionTest {
    private val settings = DeviceSettings(deviceId = "A")

    private fun decide(
        type: BatteryEventType = BatteryEventType.BATTERY_FULLY_CHARGED,
        notify: Boolean = true,
        current: NotificationOutcome? = null,
        s: DeviceSettings = settings,
        age: Duration = Duration.ofSeconds(5),
        pluggedLater: Boolean? = null,
    ) = AlertDecision.decide(type, notify, current, s, age, pluggedLater)

    @Test fun `fresh routed alert is shown`() = assertNull(decide())

    @Test fun `retransmitted event already shown is not shown again`() =
        assertEquals(NotificationOutcome.SHOWN, decide(current = NotificationOutcome.SHOWN))

    @Test fun `history-only copy is not shown`() = assertEquals(NotificationOutcome.NOT_ROUTED, decide(notify = false))

    @Test fun `fallback upgrade of history-only copy is shown`() = assertNull(decide(current = NotificationOutcome.NOT_ROUTED))

    @Test fun `disabled per-device setting suppresses`() = assertEquals(
        NotificationOutcome.SUPPRESSED_BY_SETTINGS,
        decide(type = BatteryEventType.CHARGING_STARTED, s = settings.copy(chargingStartedEnabled = false)),
    )

    @Test fun `old event delivered after reconnect is suppressed`() =
        assertEquals(NotificationOutcome.SUPPRESSED_EXPIRED, decide(age = Duration.ofHours(3)))

    @Test fun `alert contradicted by newer unplugged snapshot is suppressed`() =
        assertEquals(NotificationOutcome.SUPPRESSED_EXPIRED, decide(pluggedLater = false))

    @Test fun `charging stopped is not suppressed by unplugged snapshot`() = assertNull(
        decide(type = BatteryEventType.CHARGING_STOPPED, s = settings.copy(chargingStoppedEnabled = true), pluggedLater = false),
    )
}
