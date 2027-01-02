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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MembershipRulesTest {
    private val fp1 = "a".repeat(64)
    private val fp2 = "b".repeat(64)

    @Test fun `unknown valid member is inserted, invalid key ignored`() {
        assertEquals(MemberDecision.INSERT, MembershipRules.onMemberInfo(null, IncomingMember(0, 5, fp1)))
        assertEquals(MemberDecision.IGNORE, MembershipRules.onMemberInfo(null, IncomingMember(0, 5, "nothex")))
    }

    @Test fun `stale introduction cannot resurrect a removed device`() {
        val tomb = LocalMember(0, 5, removedVersion = 10, fingerprint = fp1)
        assertEquals(MemberDecision.IGNORE, MembershipRules.onMemberInfo(tomb, IncomingMember(0, 5, fp1)))
        assertEquals(MemberDecision.RESURRECT, MembershipRules.onMemberInfo(tomb, IncomingMember(0, 11, fp1)))
    }

    @Test fun `key change only accepted from newer pairing`() {
        val local = LocalMember(0, 5, null, fp1)
        assertEquals(MemberDecision.IGNORE, MembershipRules.onMemberInfo(local, IncomingMember(0, 5, fp2)))
        assertEquals(MemberDecision.REPLACE_KEY, MembershipRules.onMemberInfo(local, IncomingMember(0, 6, fp2)))
    }

    @Test fun `newer name wins, older name ignored`() {
        val local = LocalMember(nameVersion = 7, memberVersion = 5, removedVersion = null, fingerprint = fp1)
        assertEquals(MemberDecision.UPDATE_NAME, MembershipRules.onMemberInfo(local, IncomingMember(8, 5, fp1)))
        assertEquals(MemberDecision.IGNORE, MembershipRules.onMemberInfo(local, IncomingMember(6, 5, fp1)))
    }

    @Test fun `removal applies only if newer than the membership grant`() {
        val local = LocalMember(0, memberVersion = 10, removedVersion = null, fingerprint = fp1)
        assertFalse(MembershipRules.shouldApplyRemoval(local, 9))
        assertTrue(MembershipRules.shouldApplyRemoval(local, 10))
        assertTrue(MembershipRules.shouldApplyRemoval(null, 1))
    }
}
