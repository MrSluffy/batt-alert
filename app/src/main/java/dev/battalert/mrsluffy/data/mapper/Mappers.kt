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

import dev.battalert.mrsluffy.data.local.db.BatteryEventEntity
import dev.battalert.mrsluffy.data.local.db.DeviceEntity
import dev.battalert.mrsluffy.data.local.db.DeviceSettingsEntity
import dev.battalert.mrsluffy.data.local.db.GroupStateEntity
import dev.battalert.mrsluffy.data.remote.protocol.DeviceInfoDto
import dev.battalert.mrsluffy.data.remote.protocol.DeviceSettingsDto
import dev.battalert.mrsluffy.data.remote.protocol.GroupStateDto
import dev.battalert.mrsluffy.domain.model.BatteryEvent
import dev.battalert.mrsluffy.domain.model.BatteryEventType
import dev.battalert.mrsluffy.domain.model.ChargingSource
import dev.battalert.mrsluffy.domain.model.ChargingStatus
import dev.battalert.mrsluffy.domain.model.Device
import dev.battalert.mrsluffy.domain.model.DeviceBattery
import dev.battalert.mrsluffy.domain.model.DeviceSettings
import dev.battalert.mrsluffy.domain.model.FieldLimits
import dev.battalert.mrsluffy.domain.model.GroupState
import dev.battalert.mrsluffy.domain.model.NotificationOutcome
import dev.battalert.mrsluffy.domain.model.Thresholds
import java.time.Duration
import java.time.Instant

/** Lenient enum parsing for values that may come from a newer protocol version. */
inline fun <reified E : Enum<E>> enumOr(value: String?, default: E): E = enumValues<E>().firstOrNull { it.name == value } ?: default

fun DeviceEntity.toDomain(settings: DeviceSettings, activeDeviceId: String?): Device = Device(
    id = id,
    name = name,
    manufacturer = manufacturer,
    model = model,
    androidVersion = androidVersion,
    isSelf = isSelf,
    battery = batteryUpdatedAt?.let {
        DeviceBattery(
            percentage = batteryPercentage,
            status = enumOr(chargingStatus, ChargingStatus.UNKNOWN),
            source = enumOr(chargingSource, ChargingSource.UNKNOWN),
            pluggedIn = pluggedIn,
            updatedAt = Instant.ofEpochMilli(it),
        )
    },
    lastSeenAt = lastSeenAt?.let(Instant::ofEpochMilli),
    isActive = id == activeDeviceId,
    settings = settings,
)

fun DeviceSettingsEntity.toDomain() = DeviceSettings(
    deviceId = deviceId,
    chargingStartedEnabled = chargingStartedEnabled,
    chargingStoppedEnabled = chargingStoppedEnabled,
    thresholdEnabled = thresholdEnabled,
    thresholdPercentage = thresholdPercentage?.takeIf { it in Thresholds.allowed },
    soundEnabled = soundEnabled,
    vibrationEnabled = vibrationEnabled,
    version = version,
    updatedBy = updatedBy,
)

fun DeviceSettings.toEntity() = DeviceSettingsEntity(
    deviceId, chargingStartedEnabled, chargingStoppedEnabled, thresholdEnabled, thresholdPercentage,
    soundEnabled, vibrationEnabled, version, updatedBy,
)

fun DeviceSettingsEntity.toDto() = DeviceSettingsDto(
    deviceId, chargingStartedEnabled, chargingStoppedEnabled, thresholdEnabled, thresholdPercentage,
    soundEnabled, vibrationEnabled, version, updatedBy,
)

fun DeviceSettingsDto.toEntity() = DeviceSettingsEntity(
    deviceId = deviceId,
    chargingStartedEnabled = chargingStartedEnabled,
    chargingStoppedEnabled = chargingStoppedEnabled,
    thresholdEnabled = thresholdEnabled,
    thresholdPercentage = thresholdPercentage?.takeIf { it in Thresholds.allowed },
    soundEnabled = soundEnabled,
    vibrationEnabled = vibrationEnabled,
    version = version,
    updatedBy = updatedBy,
)

fun GroupStateEntity.toDomain() = GroupState(
    activeDeviceId = activeDeviceId,
    activeVersion = activeVersion,
    activeSetBy = activeSetBy,
    defaultThreshold = defaultThreshold.takeIf { it in Thresholds.allowed } ?: Thresholds.DEFAULT,
    fallbackEnabled = fallbackEnabled,
    fallbackDelay = Duration.ofMinutes(fallbackDelayMinutes.toLong()),
    preferencesVersion = preferencesVersion,
    preferencesSetBy = preferencesSetBy,
)

fun GroupState.toEntity() = GroupStateEntity(
    activeDeviceId = activeDeviceId,
    activeVersion = activeVersion,
    activeSetBy = activeSetBy,
    defaultThreshold = defaultThreshold,
    fallbackEnabled = fallbackEnabled,
    fallbackDelayMinutes = fallbackDelay.toMinutes().toInt(),
    preferencesVersion = preferencesVersion,
    preferencesSetBy = preferencesSetBy,
)

fun GroupStateEntity.toDto() = GroupStateDto(
    activeDeviceId,
    activeVersion,
    activeSetBy,
    defaultThreshold,
    fallbackEnabled,
    fallbackDelayMinutes,
    preferencesVersion,
    preferencesSetBy,
)

fun GroupStateDto.toEntity() = GroupStateEntity(
    activeDeviceId = activeDeviceId,
    activeVersion = activeVersion,
    activeSetBy = activeSetBy,
    defaultThreshold = defaultThreshold.takeIf { it in Thresholds.allowed } ?: Thresholds.DEFAULT,
    fallbackEnabled = fallbackEnabled,
    fallbackDelayMinutes = fallbackDelayMinutes.coerceIn(0, 60),
    preferencesVersion = preferencesVersion,
    preferencesSetBy = preferencesSetBy,
)

fun DeviceEntity.toInfoDto() = DeviceInfoDto(
    id = id, name = name, nameVersion = nameVersion, manufacturer = manufacturer, model = model,
    androidVersion = androidVersion, keyFingerprint = keyFingerprint.orEmpty(), memberVersion = memberVersion,
    host = lastHost, port = lastPort,
)

/** A device name for display: peer-supplied names are clamped, and a blank name falls back to the model. */
fun deviceDisplayName(name: String, model: String): String =
    name.take(FieldLimits.DEVICE_NAME).ifBlank { model.take(FieldLimits.DEVICE_NAME) }

/** TCP ports outside 1..65535 (from a misbehaving peer) are treated as unknown. */
fun Int?.validPortOrNull(): Int? = this?.takeIf { it in 1..65535 }

/**
 * Row for a paired peer described by [this]. Hardware text is clamped to [FieldLimits]. When the peer
 * is already known ([existing]), its battery snapshot, contact time and pairing time are kept, so
 * re-introducing a member never loses state. The endpoint defaults to the last one that worked,
 * then to the peer's own hint.
 */
fun DeviceInfoDto.toPeerEntity(
    memberVersion: Long,
    pairedAt: Long,
    existing: DeviceEntity? = null,
    host: String? = existing?.lastHost ?: this.host,
    port: Int? = existing?.lastPort ?: this.port,
    lastSeenAt: Long? = existing?.lastSeenAt,
): DeviceEntity = DeviceEntity(
    id = id,
    name = deviceDisplayName(name, model),
    nameVersion = nameVersion,
    manufacturer = manufacturer.take(FieldLimits.HARDWARE_FIELD),
    model = model.take(FieldLimits.HARDWARE_FIELD),
    androidVersion = androidVersion.take(FieldLimits.HARDWARE_FIELD),
    isSelf = false,
    keyFingerprint = keyFingerprint,
    batteryPercentage = existing?.batteryPercentage,
    chargingStatus = existing?.chargingStatus ?: ChargingStatus.UNKNOWN.name,
    chargingSource = existing?.chargingSource ?: ChargingSource.UNKNOWN.name,
    pluggedIn = existing?.pluggedIn ?: false,
    batteryObservedAt = existing?.batteryObservedAt,
    batteryUpdatedAt = existing?.batteryUpdatedAt,
    lastSeenAt = lastSeenAt,
    lastHost = host,
    lastPort = port.validPortOrNull(),
    pairedAt = existing?.pairedAt ?: pairedAt,
    memberVersion = memberVersion,
)

fun BatteryEventEntity.toDomain() = BatteryEvent(
    id = id,
    sourceDeviceId = sourceDeviceId,
    type = enumOr(type, BatteryEventType.CHARGING_STARTED),
    batteryPercentage = percentage,
    chargingStatus = enumOr(chargingStatus, ChargingStatus.UNKNOWN),
    sessionId = sessionId,
    thresholdPercentage = threshold,
    occurredAt = Instant.ofEpochMilli(occurredAt),
    receivedAt = Instant.ofEpochMilli(receivedAt),
)

fun BatteryEvent.toEntity(outcome: NotificationOutcome) = BatteryEventEntity(
    id = id,
    sourceDeviceId = sourceDeviceId,
    type = type.name,
    percentage = batteryPercentage,
    chargingStatus = chargingStatus.name,
    sessionId = sessionId,
    threshold = thresholdPercentage,
    occurredAt = occurredAt.toEpochMilli(),
    receivedAt = receivedAt.toEpochMilli(),
    notificationOutcome = outcome.name,
)

fun defaultSettings(deviceId: String) = DeviceSettingsEntity(
    deviceId = deviceId,
    chargingStartedEnabled = true,
    chargingStoppedEnabled = false,
    thresholdEnabled = true,
    thresholdPercentage = null,
    soundEnabled = true,
    vibrationEnabled = true,
    version = 0,
    updatedBy = "",
)

val DefaultGroupStateEntity: GroupStateEntity = GroupState.Default.toEntity()
