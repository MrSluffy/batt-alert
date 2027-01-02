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
import dev.battalert.mrsluffy.domain.model.BatteryHealth
import dev.battalert.mrsluffy.domain.model.BatteryState
import dev.battalert.mrsluffy.domain.model.ChargingSource
import dev.battalert.mrsluffy.domain.model.ChargingStatus
import java.time.Instant
import kotlin.math.roundToInt

/** Raw values from an ACTION_BATTERY_CHANGED intent, kept Android-type free for testing. */
data class RawBattery(val level: Int, val scale: Int, val status: Int, val plugged: Int, val temperatureTenthsC: Int, val health: Int)

object BatteryStateMapper {

    fun map(raw: RawBattery, now: Instant): BatteryState = BatteryState(
        percentage = percentage(raw.level, raw.scale),
        status = status(raw.status),
        source = source(raw.plugged),
        temperatureCelsius = if (raw.temperatureTenthsC == Int.MIN_VALUE) null else raw.temperatureTenthsC / 10f,
        health = health(raw.health),
        timestamp = now,
    )

    fun percentage(level: Int, scale: Int): Int? {
        if (level < 0 || scale <= 0) return null
        return (level * 100f / scale).roundToInt().coerceIn(0, 100)
    }

    fun status(value: Int): ChargingStatus = when (value) {
        BatteryManager.BATTERY_STATUS_CHARGING -> ChargingStatus.CHARGING
        BatteryManager.BATTERY_STATUS_DISCHARGING -> ChargingStatus.DISCHARGING
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> ChargingStatus.NOT_CHARGING
        BatteryManager.BATTERY_STATUS_FULL -> ChargingStatus.FULL
        else -> ChargingStatus.UNKNOWN
    }

    fun source(plugged: Int): ChargingSource = when {
        plugged <= 0 -> ChargingSource.NONE
        plugged and BatteryManager.BATTERY_PLUGGED_AC != 0 -> ChargingSource.AC
        plugged and BatteryManager.BATTERY_PLUGGED_USB != 0 -> ChargingSource.USB
        plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS != 0 -> ChargingSource.WIRELESS
        plugged and BatteryManager.BATTERY_PLUGGED_DOCK != 0 -> ChargingSource.DOCK
        else -> ChargingSource.UNKNOWN
    }

    fun health(value: Int): BatteryHealth = when (value) {
        BatteryManager.BATTERY_HEALTH_GOOD -> BatteryHealth.GOOD
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> BatteryHealth.OVERHEAT
        BatteryManager.BATTERY_HEALTH_DEAD -> BatteryHealth.DEAD
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> BatteryHealth.OVER_VOLTAGE
        BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> BatteryHealth.FAILURE
        BatteryManager.BATTERY_HEALTH_COLD -> BatteryHealth.COLD
        else -> BatteryHealth.UNKNOWN
    }
}
