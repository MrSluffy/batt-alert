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
package dev.battalert.mrsluffy.data.repository

import androidx.room.withTransaction
import dev.battalert.mrsluffy.data.local.db.BattAlertDatabase
import dev.battalert.mrsluffy.data.local.db.DeviceEntity
import dev.battalert.mrsluffy.data.local.prefs.LocalPreferences
import dev.battalert.mrsluffy.data.mapper.DefaultGroupStateEntity
import dev.battalert.mrsluffy.data.mapper.defaultSettings
import dev.battalert.mrsluffy.data.mapper.toDomain
import dev.battalert.mrsluffy.data.mapper.toDto
import dev.battalert.mrsluffy.data.mapper.toEntity
import dev.battalert.mrsluffy.data.mapper.toInfoDto
import dev.battalert.mrsluffy.data.remote.protocol.ActiveChangedBody
import dev.battalert.mrsluffy.data.remote.protocol.MembersBody
import dev.battalert.mrsluffy.data.remote.protocol.RemovedMemberDto
import dev.battalert.mrsluffy.data.remote.protocol.SettingsBody
import dev.battalert.mrsluffy.data.sync.OutboxFactory
import dev.battalert.mrsluffy.data.sync.OutboxKind
import dev.battalert.mrsluffy.data.sync.enqueue
import dev.battalert.mrsluffy.domain.model.Device
import dev.battalert.mrsluffy.domain.model.DeviceSettings
import dev.battalert.mrsluffy.domain.model.FieldLimits
import dev.battalert.mrsluffy.domain.repository.DeviceRepository
import dev.battalert.mrsluffy.domain.repository.SyncScheduler
import dev.battalert.mrsluffy.domain.sync.HybridClock
import dev.battalert.mrsluffy.platform.device.DeviceInfoProvider
import dev.battalert.mrsluffy.platform.security.IdentityKeyManager
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
class DefaultDeviceRepository @Inject constructor(
    private val db: BattAlertDatabase,
    private val prefs: LocalPreferences,
    private val deviceInfo: DeviceInfoProvider,
    private val identity: IdentityKeyManager,
    private val hlc: HybridClock,
    private val outboxFactory: OutboxFactory,
    private val syncScheduler: SyncScheduler,
    private val clock: Clock,
) : DeviceRepository {

    private val devices = db.deviceDao()
    private val settings = db.deviceSettingsDao()
    private val group = db.groupStateDao()
    private val outbox = db.outboxDao()
    private val selfMutex = Mutex()

    override fun observeDevices(): Flow<List<Device>> =
        combine(devices.observeAll(), settings.observeAll(), group.observe()) { list, allSettings, g ->
            val byId = allSettings.associateBy { it.deviceId }
            list.map { d ->
                d.toDomain((byId[d.id] ?: defaultSettings(d.id)).toDomain(), g?.activeDeviceId)
            }
        }

    override fun observeDevice(id: String): Flow<Device?> = combine(devices.observe(id), settings.observe(id), group.observe()) { d, s, g ->
        d?.toDomain((s ?: defaultSettings(id)).toDomain(), g?.activeDeviceId)
    }

    override suspend fun ensureSelf(): Device = selfMutex.withLock {
        val selfId = prefs.selfDeviceId()
        val hw = deviceInfo.hardware()
        val fingerprint = identity.fingerprint()
        db.withTransaction {
            val existing = devices.getSelf()
            val now = clock.millis()
            val row = existing?.copy(
                // OS updates change the version; the user-chosen name is preserved.
                androidVersion = hw.androidVersion,
                keyFingerprint = fingerprint,
            ) ?: DeviceEntity(
                id = selfId,
                name = hw.suggestedName,
                manufacturer = hw.manufacturer,
                model = hw.model,
                androidVersion = hw.androidVersion,
                isSelf = true,
                keyFingerprint = fingerprint,
                lastSeenAt = now,
                pairedAt = now,
            )
            if (row != existing) devices.upsert(row)
            if (settings.get(selfId) == null) settings.upsert(defaultSettings(selfId))
            // A lone device is its own active device.
            if (group.get() == null) {
                group.upsert(DefaultGroupStateEntity.copy(activeDeviceId = selfId, activeSetBy = selfId))
            }
            group.get()?.let { hlc.observe(maxOf(it.activeVersion, it.preferencesVersion)) }
            row.toDomain((settings.get(selfId) ?: defaultSettings(selfId)).toDomain(), group.get()?.activeDeviceId)
        }
    }

    override suspend fun rename(id: String, name: String) {
        val clean = name.trim().take(FieldLimits.DEVICE_NAME)
        require(clean.isNotEmpty()) { "Name must not be empty" }
        ensureSelf()
        db.withTransaction {
            devices.rename(id, clean, hlc.next())
            val updated = devices.get(id) ?: return@withTransaction
            val peers = devices.getPeers().map { it.id }
            outbox.enqueue(
                outboxFactory.control(peers, MembersBody(added = listOf(updated.toInfoDto()), removed = emptyList())),
            )
        }
        syncScheduler.requestSync()
    }

    override suspend fun updateSettings(settings: DeviceSettings) {
        val self = ensureSelf()
        val stamped = settings.copy(version = hlc.next(), updatedBy = self.id).toEntity()
        db.withTransaction {
            this.settings.upsert(stamped)
            val peers = devices.getPeers().map { it.id }
            outbox.enqueue(
                outboxFactory.control(peers, SettingsBody(stamped.toDto())),
            )
        }
        syncScheduler.requestSync()
    }

    override suspend fun removeDevice(id: String) {
        val self = ensureSelf()
        if (id == self.id) return leaveGroup()
        db.withTransaction {
            val version = hlc.next()
            devices.markRemoved(id, version)
            outbox.deleteForDestination(id)
            settings.delete(id)
            val remaining = devices.getPeers().map { it.id }
            // Remaining peers drop it; the removed device itself is told so it forgets the group.
            outbox.enqueue(
                outboxFactory.control(remaining + id, MembersBody(added = emptyList(), removed = listOf(RemovedMemberDto(id, version)))),
            )
            reassignActiveIfNeeded(removedId = id, selfId = self.id, peers = remaining)
        }
        syncScheduler.requestSync()
    }

    override suspend fun leaveGroup() {
        val self = ensureSelf()
        db.withTransaction {
            val peers = devices.getPeers()
            val version = hlc.next()
            outbox.enqueue(
                outboxFactory.control(
                    peers.map {
                        it.id
                    },
                    MembersBody(added = emptyList(), removed = listOf(RemovedMemberDto(self.id, version))),
                ),
            )
            peers.forEach { devices.markRemoved(it.id, version) }
            group.upsert(DefaultGroupStateEntity.copy(activeDeviceId = self.id, activeVersion = hlc.next(), activeSetBy = self.id))
        }
        syncScheduler.requestSync()
    }

    /** If the active device was removed, make this device active and tell the others. */
    private suspend fun reassignActiveIfNeeded(removedId: String, selfId: String, peers: List<String>) {
        val g = group.get() ?: return
        if (g.activeDeviceId != removedId) return
        val updated = g.copy(activeDeviceId = selfId, activeVersion = hlc.next(), activeSetBy = selfId)
        group.upsert(updated)
        outbox.enqueue(
            outboxFactory.control(peers, ActiveChangedBody(updated.toDto())),
        )
    }
}
