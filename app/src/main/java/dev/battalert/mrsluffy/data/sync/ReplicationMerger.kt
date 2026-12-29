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
import dev.battalert.mrsluffy.data.local.db.DeviceEntity
import dev.battalert.mrsluffy.data.mapper.DefaultGroupStateEntity
import dev.battalert.mrsluffy.data.mapper.defaultSettings
import dev.battalert.mrsluffy.data.mapper.deviceDisplayName
import dev.battalert.mrsluffy.data.mapper.toEntity
import dev.battalert.mrsluffy.data.mapper.toPeerEntity
import dev.battalert.mrsluffy.data.remote.protocol.DeviceInfoDto
import dev.battalert.mrsluffy.data.remote.protocol.DeviceSettingsDto
import dev.battalert.mrsluffy.data.remote.protocol.GroupStateDto
import dev.battalert.mrsluffy.data.remote.protocol.RemovedMemberDto
import dev.battalert.mrsluffy.domain.sync.HybridClock
import dev.battalert.mrsluffy.domain.sync.IncomingMember
import dev.battalert.mrsluffy.domain.sync.LocalMember
import dev.battalert.mrsluffy.domain.sync.MemberDecision
import dev.battalert.mrsluffy.domain.sync.MembershipRules
import java.time.Clock
import javax.inject.Inject

/**
 * Applies replicated state received from trusted peers. Every merge is idempotent and
 * order-independent (LWW + tombstones), so retransmissions and reordering are harmless.
 * Must be called inside a Room transaction.
 */
class ReplicationMerger @Inject constructor(private val db: BattAlertDatabase, private val hlc: HybridClock, private val clock: Clock) {
    private val devices = db.deviceDao()
    private val settings = db.deviceSettingsDao()
    private val group = db.groupStateDao()

    suspend fun mergeGroup(dto: GroupStateDto, selfId: String) {
        val local = group.get() ?: DefaultGroupStateEntity.copy(activeDeviceId = selfId, activeSetBy = selfId)
        val incoming = dto.toEntity()
        var merged = local
        if (HybridClock.wins(incoming.activeVersion, incoming.activeSetBy, local.activeVersion, local.activeSetBy)) {
            merged = merged.copy(
                activeDeviceId = incoming.activeDeviceId,
                activeVersion = incoming.activeVersion,
                activeSetBy = incoming.activeSetBy,
            )
        }
        if (HybridClock.wins(incoming.preferencesVersion, incoming.preferencesSetBy, local.preferencesVersion, local.preferencesSetBy)) {
            merged = merged.copy(
                defaultThreshold = incoming.defaultThreshold,
                fallbackEnabled = incoming.fallbackEnabled,
                fallbackDelayMinutes = incoming.fallbackDelayMinutes,
                preferencesVersion = incoming.preferencesVersion,
                preferencesSetBy = incoming.preferencesSetBy,
            )
        }
        hlc.observe(maxOf(dto.activeVersion, dto.preferencesVersion))
        if (merged != local) group.upsert(merged)
    }

    suspend fun mergeSettings(dto: DeviceSettingsDto) {
        // Only for current members; settings of unknown devices are dropped (they arrive again with status).
        val member = devices.get(dto.deviceId)?.takeIf { it.removedVersion == null } ?: return
        val local = settings.get(member.id)
        if (local == null || HybridClock.wins(dto.version, dto.updatedBy, local.version, local.updatedBy)) {
            settings.upsert(dto.toEntity())
        }
        hlc.observe(dto.version)
    }

    /** @return true if a device became newly known (caller may want to contact it). */
    suspend fun mergeMember(info: DeviceInfoDto, selfId: String): Boolean {
        if (info.id == selfId) return false
        val local = devices.get(info.id)
        val decision = MembershipRules.onMemberInfo(
            local?.let { LocalMember(it.nameVersion, it.memberVersion, it.removedVersion, it.keyFingerprint) },
            IncomingMember(info.nameVersion, info.memberVersion, info.keyFingerprint),
        )
        hlc.observe(maxOf(info.nameVersion, info.memberVersion))
        when (decision) {
            MemberDecision.IGNORE -> return false

            MemberDecision.UPDATE_NAME -> devices.rename(info.id, deviceDisplayName(info.name, info.model), info.nameVersion)

            MemberDecision.INSERT, MemberDecision.RESURRECT, MemberDecision.REPLACE_KEY -> {
                devices.upsert(info.toPeerEntity(memberVersion = info.memberVersion, pairedAt = clock.millis(), existing = local))
                if (settings.get(info.id) == null) settings.upsert(defaultSettings(info.id))
            }
        }
        if (local?.lastHost == null && info.host != null && info.port != null) {
            devices.updateEndpoint(info.id, info.host, info.port)
        }
        return decision != MemberDecision.UPDATE_NAME
    }

    /** @return true if *this* device was removed from the group. */
    suspend fun applyRemovals(removed: List<RemovedMemberDto>, selfId: String): Boolean {
        var selfRemoved = false
        for (r in removed) {
            hlc.observe(r.removedVersion)
            if (r.id == selfId) {
                selfRemoved = true
                continue
            }
            val local = devices.get(r.id)
            val apply = MembershipRules.shouldApplyRemoval(
                local?.let { LocalMember(it.nameVersion, it.memberVersion, it.removedVersion, it.keyFingerprint) },
                r.removedVersion,
            )
            if (!apply) continue
            if (local == null) {
                devices.upsert(tombstone(r))
            } else {
                devices.markRemoved(r.id, r.removedVersion)
                settings.delete(r.id)
                db.outboxDao().deleteForDestination(r.id)
            }
        }
        if (selfRemoved) forgetGroup(selfId)
        return selfRemoved
    }

    /** Another device removed us: forget all peers silently (no messages back). */
    suspend fun forgetGroup(selfId: String) {
        val version = hlc.next()
        devices.getPeers().forEach {
            devices.markRemoved(it.id, version)
            settings.delete(it.id)
            db.outboxDao().deleteForDestination(it.id)
        }
        group.upsert(DefaultGroupStateEntity.copy(activeDeviceId = selfId, activeVersion = hlc.next(), activeSetBy = selfId))
    }

    /** A removal we learned about before (or without) ever knowing the device: only its id and version. */
    private fun tombstone(r: RemovedMemberDto) =
        DeviceEntity(id = r.id, name = "", isSelf = false, pairedAt = clock.millis(), removedVersion = r.removedVersion)
}
