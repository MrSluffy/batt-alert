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
package dev.battalert.mrsluffy.data.sync

import dev.battalert.mrsluffy.data.local.db.BattAlertDatabase
import dev.battalert.mrsluffy.data.mapper.DefaultGroupStateEntity
import dev.battalert.mrsluffy.data.mapper.toDto
import dev.battalert.mrsluffy.data.mapper.toInfoDto
import dev.battalert.mrsluffy.data.network.LocalEndpointState
import dev.battalert.mrsluffy.data.remote.protocol.BatterySnapshotDto
import dev.battalert.mrsluffy.data.remote.protocol.RemovedMemberDto
import dev.battalert.mrsluffy.data.remote.protocol.StatusBody
import javax.inject.Inject

/** Builds the anti-entropy status message from the local database. Call inside a transaction when consistency matters. */
class StatusBodyFactory @Inject constructor(private val db: BattAlertDatabase, private val endpoint: LocalEndpointState) {
    suspend fun build(): StatusBody? {
        val listenPort = endpoint.port.value
        val self = db.deviceDao().getSelf() ?: return null
        val battery = self.batteryObservedAt?.let {
            BatterySnapshotDto(self.batteryPercentage, self.chargingStatus, self.chargingSource, self.pluggedIn, it)
        }
        return StatusBody(
            device = self.toInfoDto().copy(host = null, port = listenPort),
            battery = battery,
            group = (db.groupStateDao().get() ?: DefaultGroupStateEntity).toDto(),
            settings = db.deviceSettingsDao().getAll().map { it.toDto() },
            members = (db.deviceDao().getPeers() + self).map { it.toInfoDto() },
            listenPort = listenPort,
            removed = db.deviceDao().getTombstones().mapNotNull { t -> t.removedVersion?.let { RemovedMemberDto(t.id, it) } },
        )
    }
}
