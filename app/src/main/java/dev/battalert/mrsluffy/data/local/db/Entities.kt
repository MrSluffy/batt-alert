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
package dev.battalert.mrsluffy.data.local.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Every known device, including this one ([isSelf]). Defaults describe a device with no battery
 * snapshot, no known endpoint and no membership history, so callers only state what they know.
 * (Kotlin defaults only; the SQL schema is unchanged.)
 */
@Entity(tableName = "devices")
data class DeviceEntity(
    // Field order defines the table's column order and Room's schema hash: do not reorder.
    @PrimaryKey val id: String,
    val name: String,
    val nameVersion: Long = 0,
    val manufacturer: String = "",
    val model: String = "",
    val androidVersion: String = "",
    val isSelf: Boolean,
    /** SHA-256 of the device's TLS public key (hex). Null only for legacy/self rows before key creation. */
    val keyFingerprint: String? = null,
    val batteryPercentage: Int? = null,
    val chargingStatus: String = UNKNOWN,
    val chargingSource: String = UNKNOWN,
    val pluggedIn: Boolean = false,
    /** Source-device clock of the snapshot; used for ordering only. */
    val batteryObservedAt: Long? = null,
    /** Local clock when this device last learned the snapshot; used for staleness. */
    val batteryUpdatedAt: Long? = null,
    /** Local clock of the last authenticated contact. */
    val lastSeenAt: Long? = null,
    val lastHost: String? = null,
    val lastPort: Int? = null,
    val pairedAt: Long,
    /** HLC version of the membership grant; compared against [removedVersion] tombstones. */
    val memberVersion: Long = 0,
    /** Non-null = unpaired. Row is kept as a tombstone so stale peers cannot resurrect it. */
    val removedVersion: Long? = null,
) {
    private companion object {
        /** Matches ChargingStatus.UNKNOWN / ChargingSource.UNKNOWN; kept as a literal so the entity has no domain imports. */
        const val UNKNOWN = "UNKNOWN"
    }
}

@Entity(tableName = "device_settings")
data class DeviceSettingsEntity(
    @PrimaryKey val deviceId: String,
    val chargingStartedEnabled: Boolean,
    val chargingStoppedEnabled: Boolean,
    val thresholdEnabled: Boolean,
    val thresholdPercentage: Int?,
    val soundEnabled: Boolean,
    val vibrationEnabled: Boolean,
    val version: Long,
    val updatedBy: String,
)

/** Replicated, group-wide settings. Single row (id = 0). Each field group has its own LWW version. */
@Entity(tableName = "group_state")
data class GroupStateEntity(
    @PrimaryKey val id: Int = 0,
    val activeDeviceId: String?,
    val activeVersion: Long,
    val activeSetBy: String,
    val defaultThreshold: Int,
    val fallbackEnabled: Boolean,
    val fallbackDelayMinutes: Int,
    val preferencesVersion: Long,
    val preferencesSetBy: String,
)

@Entity(
    tableName = "battery_events",
    indices = [Index("sourceDeviceId", "occurredAt"), Index("receivedAt")],
)
data class BatteryEventEntity(
    @PrimaryKey val id: String,
    val sourceDeviceId: String,
    val type: String,
    val percentage: Int?,
    val chargingStatus: String,
    val sessionId: String,
    val threshold: Int?,
    val occurredAt: Long,
    val receivedAt: Long,
    /** What this device did about notifying; see NotificationOutcome. */
    val notificationOutcome: String,
)

/**
 * Outgoing protocol messages, one row per destination. [messageId] is the idempotency key.
 * Status messages use a fixed id per destination and are coalesced (latest wins).
 */
@Entity(
    tableName = "outbox",
    primaryKeys = ["messageId", "destinationDeviceId"],
    indices = [Index("state", "nextAttemptAt"), Index("destinationDeviceId")],
)
data class OutboxEntity(
    val messageId: String,
    val destinationDeviceId: String,
    val kind: String,
    /** Serialized protocol body. */
    val payload: String,
    /** For event messages: whether the destination should raise a notification. */
    val notify: Boolean,
    val isFallback: Boolean,
    /** Fallback copies to other devices were already created for this (alert) row. */
    val fallbackTriggered: Boolean,
    val createdAt: Long,
    val expiresAt: Long,
    val state: String,
    val attempts: Int,
    val nextAttemptAt: Long,
    val lastAttemptAt: Long?,
    val deliveredAt: Long?,
    /** Destination reported it displayed a notification. Null until acknowledged. */
    val peerDisplayed: Boolean?,
    val lastError: String?,
)

/** Single-row persisted charging tracker state (JSON). Written in the same transaction as events. */
@Entity(tableName = "tracker_state")
data class TrackerStateEntity(@PrimaryKey val id: Int = 0, @ColumnInfo(name = "json") val json: String)
