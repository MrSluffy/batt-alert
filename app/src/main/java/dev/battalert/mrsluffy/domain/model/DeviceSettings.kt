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

object Thresholds {
    val allowed: List<Int> = listOf(80, 85, 90, 95, 100)
    const val DEFAULT = 100

    fun validate(value: Int): Int {
        require(value in allowed) { "Unsupported threshold $value" }
        return value
    }
}

/**
 * Per-device alert configuration. It describes alerts *about* [deviceId], so it is evaluated by
 * that device and shared with every paired phone.
 *
 * [thresholdPercentage] null means "use the group default".
 * [version] is a hybrid logical timestamp used for last-writer-wins replication.
 */
data class DeviceSettings(
    val deviceId: String,
    val chargingStartedEnabled: Boolean = true,
    val chargingStoppedEnabled: Boolean = false,
    val thresholdEnabled: Boolean = true,
    val thresholdPercentage: Int? = null,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val version: Long = 0,
    val updatedBy: String = "",
) {
    init {
        thresholdPercentage?.let(Thresholds::validate)
    }

    fun effectiveThreshold(groupDefault: Int): Int = thresholdPercentage ?: groupDefault

    fun notifies(type: BatteryEventType): Boolean = when (type) {
        BatteryEventType.CHARGING_STARTED -> chargingStartedEnabled
        BatteryEventType.CHARGING_STOPPED -> chargingStoppedEnabled
        BatteryEventType.BATTERY_THRESHOLD_REACHED, BatteryEventType.BATTERY_FULLY_CHARGED -> thresholdEnabled
    }
}
