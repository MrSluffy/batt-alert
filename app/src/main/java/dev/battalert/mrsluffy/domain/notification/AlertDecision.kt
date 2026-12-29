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

/**
 * Decides whether an event should produce a notification on this device.
 * Returns null to show it, or the reason it is suppressed.
 */
object AlertDecision {
    fun decide(
        type: BatteryEventType,
        notifyRequested: Boolean,
        currentOutcome: NotificationOutcome?,
        settings: DeviceSettings,
        /** Age measured entirely on the source device's clock, so clock skew does not matter. */
        eventAge: Duration,
        /** Source device's latest known plug state, if we have a snapshot newer than the event. */
        newerSourcePluggedIn: Boolean?,
    ): NotificationOutcome? {
        if (currentOutcome == NotificationOutcome.SHOWN) return NotificationOutcome.SHOWN
        if (!notifyRequested) return currentOutcome ?: NotificationOutcome.NOT_ROUTED
        if (!settings.notifies(type)) return NotificationOutcome.SUPPRESSED_BY_SETTINGS
        if (eventAge.isNegative.not() && eventAge > type.notificationTtl) return NotificationOutcome.SUPPRESSED_EXPIRED
        // A charging alert is misleading if we already know the phone has since been unplugged.
        if (type != BatteryEventType.CHARGING_STOPPED && newerSourcePluggedIn == false) {
            return NotificationOutcome.SUPPRESSED_EXPIRED
        }
        return null
    }
}
