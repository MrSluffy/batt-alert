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

import java.time.Instant

enum class ChargingStatus { CHARGING, DISCHARGING, NOT_CHARGING, FULL, UNKNOWN }

enum class ChargingSource { NONE, AC, USB, WIRELESS, DOCK, UNKNOWN }

enum class BatteryHealth { GOOD, OVERHEAT, DEAD, OVER_VOLTAGE, FAILURE, COLD, UNKNOWN }

/**
 * Normalized battery snapshot. Pure Kotlin so business rules stay unit-testable.
 *
 * [percentage] is null when the platform did not report a usable level.
 */
data class BatteryState(
    val percentage: Int?,
    val status: ChargingStatus,
    val source: ChargingSource,
    val temperatureCelsius: Float?,
    val health: BatteryHealth,
    val timestamp: Instant,
) {
    init {
        require(percentage == null || percentage in 0..100) { "percentage out of range: $percentage" }
    }

    /**
     * Whether a charger is connected. This defines a charging session, not [ChargingStatus.CHARGING]:
     * phones with charge limiting report NOT_CHARGING while still plugged in, and that is exactly
     * the state the user wants to be told about.
     *
     * Null when the platform gave no usable signal; callers should keep their previous assumption.
     */
    val isPluggedIn: Boolean?
        get() = when {
            source != ChargingSource.NONE && source != ChargingSource.UNKNOWN -> true
            status == ChargingStatus.CHARGING || status == ChargingStatus.FULL -> true
            source == ChargingSource.NONE -> false
            status == ChargingStatus.DISCHARGING -> false
            else -> null
        }

    val isCharging: Boolean get() = isPluggedIn == true
}
