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

data class DeviceBattery(
    val percentage: Int?,
    val status: ChargingStatus,
    val source: ChargingSource,
    val pluggedIn: Boolean,
    /** Local time this snapshot was learned. */
    val updatedAt: Instant,
) {
    /**
     * Charging devices publish every percent change, so a short silence is suspicious.
     * Idle devices publish on larger changes only.
     */
    fun isStale(now: Instant): Boolean {
        val limit = if (pluggedIn) Duration.ofMinutes(10) else Duration.ofMinutes(60)
        return Duration.between(updatedAt, now) > limit
    }
}

/** Live link state, owned by the connection layer. */
enum class ConnectionState { CONNECTED, CONNECTING, DISCONNECTED, OFFLINE, PERMISSION_REQUIRED }

data class Device(
    val id: String,
    val name: String,
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val isSelf: Boolean,
    val battery: DeviceBattery?,
    val lastSeenAt: Instant?,
    val isActive: Boolean,
    val settings: DeviceSettings,
)

/** Group-wide replicated settings. Versions are hybrid logical timestamps (last writer wins). */
data class GroupState(
    val activeDeviceId: String?,
    val activeVersion: Long,
    val activeSetBy: String,
    val defaultThreshold: Int,
    val fallbackEnabled: Boolean,
    val fallbackDelay: Duration,
    val preferencesVersion: Long,
    val preferencesSetBy: String,
) {
    companion object {
        val Default = GroupState(
            activeDeviceId = null,
            activeVersion = 0,
            activeSetBy = "",
            defaultThreshold = Thresholds.DEFAULT,
            fallbackEnabled = true,
            fallbackDelay = Duration.ofMinutes(2),
            preferencesVersion = 0,
            preferencesSetBy = "",
        )
    }
}

/** What a device did with an event it stored. Separate from transport delivery state. */
enum class NotificationOutcome {
    /** Event not addressed to this device for alerting; stored for history only. */
    NOT_ROUTED,
    PENDING,
    SHOWN,
    SUPPRESSED_BY_SETTINGS,
    SUPPRESSED_EXPIRED,
    SUPPRESSED_NO_PERMISSION,
    SUPPRESSED_CHANNEL_DISABLED,
    ;

    val displayed: Boolean get() = this == SHOWN
}
