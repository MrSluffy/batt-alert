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
package dev.battalert.mrsluffy.domain.sync

import dev.battalert.mrsluffy.domain.model.DeviceIdentifiers

/** Versions of one device row as stored locally. */
data class LocalMember(val nameVersion: Long, val memberVersion: Long, val removedVersion: Long?, val fingerprint: String?)

/** A member description received from a trusted peer. */
data class IncomingMember(val nameVersion: Long, val memberVersion: Long, val fingerprint: String)

enum class MemberDecision {
    /** Unknown device introduced by a trusted peer. */
    INSERT,

    /** Device was removed earlier but re-paired after the removal. */
    RESURRECT,

    /** Re-paired with a new key (e.g. reinstall with same id is impossible, but key reset is). */
    REPLACE_KEY,
    UPDATE_NAME,
    IGNORE,
}

/**
 * Group membership replication. Trust is transitive inside the group: a paired peer may
 * introduce or remove members. Tombstones ([LocalMember.removedVersion]) stop a lagging peer from
 * resurrecting a removed phone, while a genuinely newer pairing (higher memberVersion) wins.
 */
object MembershipRules {

    fun isValidFingerprint(value: String?): Boolean = DeviceIdentifiers.isKeyFingerprint(value)

    fun onMemberInfo(local: LocalMember?, incoming: IncomingMember): MemberDecision {
        if (!isValidFingerprint(incoming.fingerprint)) return MemberDecision.IGNORE
        if (local == null) return MemberDecision.INSERT
        val removed = local.removedVersion
        if (removed != null) {
            return if (incoming.memberVersion > removed) MemberDecision.RESURRECT else MemberDecision.IGNORE
        }
        if (incoming.fingerprint != local.fingerprint) {
            return if (incoming.memberVersion > local.memberVersion) MemberDecision.REPLACE_KEY else MemberDecision.IGNORE
        }
        return if (incoming.nameVersion > local.nameVersion) MemberDecision.UPDATE_NAME else MemberDecision.IGNORE
    }

    /** Whether a removal stamped [removedVersion] applies. Null [local] means "record a tombstone". */
    fun shouldApplyRemoval(local: LocalMember?, removedVersion: Long): Boolean {
        if (local == null) return true
        val existing = local.removedVersion
        if (existing != null) return removedVersion > existing
        return removedVersion >= local.memberVersion
    }
}
