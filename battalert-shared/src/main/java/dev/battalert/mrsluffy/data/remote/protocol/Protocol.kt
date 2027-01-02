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
package dev.battalert.mrsluffy.data.remote.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * BattAlert LAN protocol, version 1.
 *
 * Transport: mutually authenticated TLS over TCP. Frames are a 4-byte big-endian length followed
 * by UTF-8 JSON. A connection carries a sequence of request/reply pairs: [Envelope] -> [Reply].
 * Identity is the peer's TLS key fingerprint, never its IP address. [Envelope.sourceDeviceId]
 * must match the authenticated fingerprint or the message is rejected.
 */
object Protocol {
    const val VERSION = 1
    const val SERVICE_TYPE = "_battalert._tcp"
    const val MAX_FRAME_BYTES = 64 * 1024

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }
}

@Serializable
data class DeviceInfoDto(
    val id: String,
    val name: String,
    val nameVersion: Long,
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val keyFingerprint: String,
    val memberVersion: Long,
    /** Last known endpoint, a hint for peers on networks where mDNS does not work. */
    val host: String? = null,
    val port: Int? = null,
)

@Serializable
data class BatterySnapshotDto(val percentage: Int?, val status: String, val source: String, val pluggedIn: Boolean, val observedAtMs: Long)

@Serializable
data class GroupStateDto(
    val activeDeviceId: String?,
    val activeVersion: Long,
    val activeSetBy: String,
    val defaultThreshold: Int,
    val fallbackEnabled: Boolean,
    val fallbackDelayMinutes: Int,
    val preferencesVersion: Long,
    val preferencesSetBy: String,
)

@Serializable
data class DeviceSettingsDto(
    val deviceId: String,
    val chargingStartedEnabled: Boolean,
    val chargingStoppedEnabled: Boolean,
    val thresholdEnabled: Boolean,
    val thresholdPercentage: Int?,
    val soundEnabled: Boolean,
    val vibrationEnabled: Boolean,
    val version: Long,
    val updatedBy: String,
)

@Serializable
sealed interface Body

@Serializable
@SerialName("PAIR_REQUEST")
data class PairRequest(val token: String, val device: DeviceInfoDto) : Body

@Serializable
@SerialName("BATTERY_EVENT")
data class BatteryEventBody(
    val eventId: String,
    /** CHARGING_STARTED, CHARGING_STOPPED, BATTERY_THRESHOLD_REACHED, BATTERY_FULLY_CHARGED */
    val eventType: String,
    val percentage: Int?,
    val chargingStatus: String,
    val sessionId: String,
    val threshold: Int?,
    val occurredAtMs: Long,
    /** True if the destination should raise a notification, false for history only. */
    val notify: Boolean,
) : Body

/**
 * DEVICE_STATUS_UPDATED / DEVICE_ONLINE. Also the anti-entropy carrier: it includes the sender's
 * view of group state, settings and membership so peers converge after being offline.
 */
@Serializable
@SerialName("DEVICE_STATUS_UPDATED")
data class StatusBody(
    val device: DeviceInfoDto,
    val battery: BatterySnapshotDto?,
    val group: GroupStateDto,
    val settings: List<DeviceSettingsDto>,
    val members: List<DeviceInfoDto>,
    /** Port this device's server listens on; host is taken from the connection itself. */
    val listenPort: Int? = null,
    /** Tombstones, so removals converge even if the MEMBERS_UPDATED message was lost. */
    val removed: List<RemovedMemberDto> = emptyList(),
) : Body

@Serializable
@SerialName("DEVICE_ACTIVE_CHANGED")
data class ActiveChangedBody(val group: GroupStateDto) : Body

@Serializable
@SerialName("SETTINGS_UPDATED")
data class SettingsBody(val settings: DeviceSettingsDto) : Body

@Serializable
@SerialName("MEMBERS_UPDATED")
data class MembersBody(val added: List<DeviceInfoDto>, val removed: List<RemovedMemberDto>) : Body

@Serializable
data class RemovedMemberDto(val id: String, val removedVersion: Long)

/** On-demand connectivity check. Carries the sender's status so both sides refresh in one round trip. */
@Serializable
@SerialName("PING")
data class PingBody(val status: StatusBody) : Body

@Serializable
@SerialName("DEVICE_OFFLINE")
data object OfflineBody : Body

@Serializable
data class Envelope(
    val v: Int = Protocol.VERSION,
    val messageId: String,
    val sourceDeviceId: String,
    val destinationDeviceId: String,
    /** Sender clock. Used with event timestamps (same clock) to compute event age skew-free. */
    val sentAtMs: Long,
    val body: Body,
)

@Serializable
sealed interface Reply

@Serializable
enum class AckResult { ACCEPTED, DUPLICATE, REJECTED }

@Serializable
@SerialName("ACK")
data class Ack(
    val messageId: String,
    val result: AckResult,
    /** For alert events: whether a notification is visible on the destination. */
    val displayed: Boolean? = null,
    val reason: String? = null,
) : Reply

/** Reply to [PingBody] with the responder's current status. */
@Serializable
@SerialName("PONG")
data class Pong(val messageId: String, val status: StatusBody?) : Reply

@Serializable
@SerialName("PAIR_RESPONSE")
data class PairResponse(
    val accepted: Boolean,
    val device: DeviceInfoDto? = null,
    val members: List<DeviceInfoDto> = emptyList(),
    val group: GroupStateDto? = null,
    val settings: List<DeviceSettingsDto> = emptyList(),
    val reason: String? = null,
) : Reply
