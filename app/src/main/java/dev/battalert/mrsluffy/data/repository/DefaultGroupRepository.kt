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
import dev.battalert.mrsluffy.data.local.db.GroupStateEntity
import dev.battalert.mrsluffy.data.mapper.DefaultGroupStateEntity
import dev.battalert.mrsluffy.data.mapper.toDomain
import dev.battalert.mrsluffy.data.mapper.toDto
import dev.battalert.mrsluffy.data.remote.protocol.ActiveChangedBody
import dev.battalert.mrsluffy.data.sync.OutboxFactory
import dev.battalert.mrsluffy.data.sync.OutboxKind
import dev.battalert.mrsluffy.data.sync.enqueue
import dev.battalert.mrsluffy.domain.model.GroupState
import dev.battalert.mrsluffy.domain.model.Thresholds
import dev.battalert.mrsluffy.domain.repository.DeviceRepository
import dev.battalert.mrsluffy.domain.repository.GroupRepository
import dev.battalert.mrsluffy.domain.repository.SyncScheduler
import dev.battalert.mrsluffy.domain.sync.HybridClock
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class DefaultGroupRepository @Inject constructor(
    private val db: BattAlertDatabase,
    private val deviceRepository: DeviceRepository,
    private val hlc: HybridClock,
    private val outboxFactory: OutboxFactory,
    private val syncScheduler: SyncScheduler,
) : GroupRepository {

    private val dao = db.groupStateDao()

    override fun observe(): Flow<GroupState> = dao.observe().map { (it ?: DefaultGroupStateEntity).toDomain() }

    override suspend fun current(): GroupState = (dao.get() ?: DefaultGroupStateEntity).toDomain()

    override suspend fun setActiveDevice(deviceId: String) {
        val self = deviceRepository.ensureSelf()
        val isMember = deviceId == self.id || db.deviceDao().getPeers().any { it.id == deviceId }
        require(isMember) { "Unknown device" }
        update(self.id) { it.copy(activeDeviceId = deviceId, activeVersion = hlc.next(), activeSetBy = self.id) }
    }

    override suspend fun setDefaultThreshold(threshold: Int) {
        Thresholds.validate(threshold)
        val self = deviceRepository.ensureSelf()
        update(self.id) { it.copy(defaultThreshold = threshold, preferencesVersion = hlc.next(), preferencesSetBy = self.id) }
    }

    override suspend fun setFallback(enabled: Boolean, delay: Duration) {
        val minutes = delay.toMinutes().coerceIn(0, 60).toInt()
        val self = deviceRepository.ensureSelf()
        update(self.id) {
            it.copy(fallbackEnabled = enabled, fallbackDelayMinutes = minutes, preferencesVersion = hlc.next(), preferencesSetBy = self.id)
        }
    }

    private suspend fun update(selfId: String, transform: (GroupStateEntity) -> GroupStateEntity) {
        db.withTransaction {
            val updated = transform(dao.get() ?: DefaultGroupStateEntity.copy(activeDeviceId = selfId, activeSetBy = selfId))
            dao.upsert(updated)
            val peers = db.deviceDao().getPeers().map { it.id }
            db.outboxDao().enqueue(
                outboxFactory.control(peers, ActiveChangedBody(updated.toDto())),
            )
        }
        syncScheduler.requestSync()
    }
}
