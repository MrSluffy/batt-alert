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

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceDao {
    @Query("SELECT * FROM devices WHERE removedVersion IS NULL ORDER BY isSelf DESC, name COLLATE NOCASE")
    fun observeAll(): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices WHERE id = :id AND removedVersion IS NULL")
    fun observe(id: String): Flow<DeviceEntity?>

    /** Includes tombstones. */
    @Query("SELECT * FROM devices WHERE id = :id")
    suspend fun get(id: String): DeviceEntity?

    @Query("SELECT * FROM devices WHERE isSelf = 1 LIMIT 1")
    suspend fun getSelf(): DeviceEntity?

    @Query("SELECT * FROM devices WHERE isSelf = 0 AND removedVersion IS NULL")
    suspend fun getPeers(): List<DeviceEntity>

    @Query("SELECT * FROM devices WHERE isSelf = 0 AND removedVersion IS NOT NULL")
    suspend fun getTombstones(): List<DeviceEntity>

    @Query("SELECT * FROM devices WHERE isSelf = 0 AND removedVersion IS NULL")
    fun observePeers(): Flow<List<DeviceEntity>>

    /** Active (non-removed) peer with this TLS key. */
    @Query("SELECT * FROM devices WHERE keyFingerprint = :fingerprint AND isSelf = 0 AND removedVersion IS NULL LIMIT 1")
    suspend fun getByFingerprint(fingerprint: String): DeviceEntity?

    @Upsert
    suspend fun upsert(device: DeviceEntity)

    @Query("UPDATE devices SET name = :name, nameVersion = :version WHERE id = :id")
    suspend fun rename(id: String, name: String, version: Long)

    @Query("UPDATE devices SET removedVersion = :version WHERE id = :id AND isSelf = 0")
    suspend fun markRemoved(id: String, version: Long)

    @Query("DELETE FROM devices WHERE isSelf = 0")
    suspend fun deleteAllPeers()

    @Query(
        """UPDATE devices SET batteryPercentage = :percentage, chargingStatus = :status,
           chargingSource = :source, pluggedIn = :pluggedIn, batteryObservedAt = :observedAt,
           batteryUpdatedAt = :updatedAt
           WHERE id = :id AND (batteryObservedAt IS NULL OR batteryObservedAt <= :observedAt)""",
    )
    suspend fun updateBattery(
        id: String,
        percentage: Int?,
        status: String,
        source: String,
        pluggedIn: Boolean,
        observedAt: Long,
        updatedAt: Long,
    ): Int

    @Query("UPDATE devices SET lastSeenAt = :at, lastHost = COALESCE(:host, lastHost), lastPort = COALESCE(:port, lastPort) WHERE id = :id")
    suspend fun markSeen(id: String, at: Long, host: String?, port: Int?)

    @Query("UPDATE devices SET lastHost = :host, lastPort = :port WHERE id = :id")
    suspend fun updateEndpoint(id: String, host: String, port: Int)
}

@Dao
interface DeviceSettingsDao {
    @Query("SELECT * FROM device_settings")
    fun observeAll(): Flow<List<DeviceSettingsEntity>>

    @Query("SELECT * FROM device_settings WHERE deviceId = :id")
    fun observe(id: String): Flow<DeviceSettingsEntity?>

    @Query("SELECT * FROM device_settings WHERE deviceId = :id")
    suspend fun get(id: String): DeviceSettingsEntity?

    @Query("SELECT * FROM device_settings")
    suspend fun getAll(): List<DeviceSettingsEntity>

    @Upsert
    suspend fun upsert(settings: DeviceSettingsEntity)

    @Query("DELETE FROM device_settings WHERE deviceId = :id")
    suspend fun delete(id: String)
}

@Dao
interface GroupStateDao {
    @Query("SELECT * FROM group_state WHERE id = 0")
    fun observe(): Flow<GroupStateEntity?>

    @Query("SELECT * FROM group_state WHERE id = 0")
    suspend fun get(): GroupStateEntity?

    @Upsert
    suspend fun upsert(state: GroupStateEntity)
}

@Dao
interface BatteryEventDao {
    @Query("SELECT * FROM battery_events ORDER BY occurredAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<BatteryEventEntity>>

    @Query("SELECT * FROM battery_events WHERE sourceDeviceId = :deviceId ORDER BY occurredAt DESC LIMIT :limit")
    fun observeForDevice(deviceId: String, limit: Int): Flow<List<BatteryEventEntity>>

    @Query("SELECT * FROM battery_events WHERE id = :id")
    suspend fun get(id: String): BatteryEventEntity?

    /** Returns -1 if the event already exists (duplicate delivery). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(event: BatteryEventEntity): Long

    @Query("UPDATE battery_events SET notificationOutcome = :outcome WHERE id = :id")
    suspend fun setOutcome(id: String, outcome: String)

    @Query("DELETE FROM battery_events WHERE receivedAt < :before")
    suspend fun deleteOlderThan(before: Long): Int

    @Query("DELETE FROM battery_events WHERE sourceDeviceId = :deviceId")
    suspend fun deleteForDevice(deviceId: String)
}

@Dao
interface OutboxDao {
    @Upsert
    suspend fun upsert(entry: OutboxEntity)

    @Upsert
    suspend fun upsertAll(entries: List<OutboxEntity>)

    @Query("SELECT * FROM outbox WHERE state = 'PENDING' AND nextAttemptAt <= :now ORDER BY createdAt LIMIT :limit")
    suspend fun due(now: Long, limit: Int): List<OutboxEntity>

    @Query("SELECT * FROM outbox WHERE state = 'PENDING' AND destinationDeviceId = :destination ORDER BY createdAt")
    suspend fun pendingFor(destination: String): List<OutboxEntity>

    @Query("SELECT MIN(nextAttemptAt) FROM outbox WHERE state = 'PENDING'")
    suspend fun nextAttemptAt(): Long?

    @Query("SELECT COUNT(*) FROM outbox WHERE state = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM outbox WHERE messageId = :messageId")
    suspend fun forMessage(messageId: String): List<OutboxEntity>

    @Query("SELECT * FROM outbox WHERE kind = 'EVENT'")
    fun observeEventDeliveries(): Flow<List<OutboxEntity>>

    @Query("SELECT * FROM outbox WHERE messageId = :messageId AND destinationDeviceId = :destination")
    suspend fun get(messageId: String, destination: String): OutboxEntity?

    /**
     * Alert deliveries the fallback policy should act on: still undelivered after the delay, or
     * delivered but the destination could not display them (permission/channel disabled).
     */
    @Query(
        """SELECT * FROM outbox WHERE kind = 'EVENT' AND notify = 1 AND isFallback = 0
           AND fallbackTriggered = 0 AND expiresAt > :now
           AND ((state IN ('PENDING', 'FAILED') AND createdAt <= :createdBefore)
                OR (state = 'DELIVERED' AND peerDisplayed = 0))""",
    )
    suspend fun fallbackCandidates(createdBefore: Long, now: Long): List<OutboxEntity>

    @Query("UPDATE outbox SET fallbackTriggered = 1 WHERE messageId = :messageId AND destinationDeviceId = :destination")
    suspend fun markFallbackTriggered(messageId: String, destination: String)

    /** Connectivity came back: retry everything pending now instead of waiting out the backoff. */
    @Query("UPDATE outbox SET nextAttemptAt = :now WHERE state = 'PENDING' AND nextAttemptAt > :now")
    suspend fun resetBackoff(now: Long): Int

    @Query("UPDATE outbox SET nextAttemptAt = :now WHERE state = 'PENDING' AND destinationDeviceId = :destination AND nextAttemptAt > :now")
    suspend fun resetBackoffFor(destination: String, now: Long): Int

    /** Applies only if the row still holds what was sent (coalesced status / fallback upgrades win). */
    @Query(
        """UPDATE outbox SET state = :state, attempts = :attempts, nextAttemptAt = :nextAttemptAt,
           lastAttemptAt = :lastAttemptAt, deliveredAt = :deliveredAt, peerDisplayed = :peerDisplayed,
           lastError = :lastError WHERE messageId = :messageId AND destinationDeviceId = :destination
           AND payload = :sentPayload AND notify = :sentNotify""",
    )
    suspend fun updateDelivery(
        messageId: String,
        destination: String,
        sentPayload: String,
        sentNotify: Boolean,
        state: String,
        attempts: Int,
        nextAttemptAt: Long,
        lastAttemptAt: Long?,
        deliveredAt: Long?,
        peerDisplayed: Boolean?,
        lastError: String?,
    ): Int

    @Query("UPDATE outbox SET state = 'EXPIRED' WHERE state = 'PENDING' AND expiresAt <= :now")
    suspend fun expire(now: Long): Int

    @Query("DELETE FROM outbox WHERE state != 'PENDING' AND createdAt < :before")
    suspend fun pruneFinished(before: Long): Int

    @Query("DELETE FROM outbox WHERE destinationDeviceId = :deviceId")
    suspend fun deleteForDestination(deviceId: String)
}

@Dao
interface TrackerStateDao {
    @Query("SELECT * FROM tracker_state WHERE id = 0")
    suspend fun get(): TrackerStateEntity?

    @Upsert
    suspend fun upsert(state: TrackerStateEntity)
}
