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

import java.time.Duration
import java.time.Instant

enum class BatteryEventType {
    CHARGING_STARTED,
    CHARGING_STOPPED,
    BATTERY_THRESHOLD_REACHED,
    BATTERY_FULLY_CHARGED,
    ;

    /** Alert-worthy events go to the Charging Alerts channel; the rest to Device Status. */
    val isAlert: Boolean get() = this != CHARGING_STOPPED

    /**
     * How long after it occurred an event is still worth showing as a notification.
     * Older events are kept in history but never alerted, so a phone that reconnects
     * hours later does not receive misleading "unplug it now" alerts.
     */
    val notificationTtl: Duration
        get() = when (this) {
            CHARGING_STARTED -> Duration.ofMinutes(15)
            CHARGING_STOPPED -> Duration.ofMinutes(15)
            BATTERY_THRESHOLD_REACHED, BATTERY_FULLY_CHARGED -> Duration.ofMinutes(60)
        }
}

/**
 * A charging event detected on [sourceDeviceId]. [id] is a UUID generated once at detection
 * time and is the idempotency key for storage, transport and notification.
 */
data class BatteryEvent(
    val id: String,
    val sourceDeviceId: String,
    val type: BatteryEventType,
    val batteryPercentage: Int?,
    val chargingStatus: ChargingStatus,
    val sessionId: String,
    /** Threshold that triggered this event, for threshold/full events. */
    val thresholdPercentage: Int?,
    /** Source-device clock. */
    val occurredAt: Instant,
    /** Local clock of the device storing the event. */
    val receivedAt: Instant,
)
