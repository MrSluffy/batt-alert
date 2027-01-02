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
package dev.battalert.mrsluffy.domain.routing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EventRoutingPolicyTest {
    private val peers = listOf("B", "C")

    @Test fun `only the active peer is asked to notify`() {
        val plan = EventRoutingPolicy.route(selfId = "A", activeDeviceId = "B", peerIds = peers)
        assertFalse(plan.notifyLocally)
        assertEquals(listOf(Delivery("B", true), Delivery("C", false)), plan.deliveries)
    }

    @Test fun `self active notifies locally and peers get history`() {
        val plan = EventRoutingPolicy.route("A", "A", peers)
        assertTrue(plan.notifyLocally)
        assertTrue(plan.deliveries.none { it.notify })
        assertEquals(2, plan.deliveries.size)
    }

    @Test fun `unknown active device notifies everyone`() {
        val plan = EventRoutingPolicy.route("A", "Z", peers)
        assertTrue(plan.notifyLocally)
        assertTrue(plan.deliveries.all { it.notify })
    }

    @Test fun `no active device and no peers notifies locally`() {
        val plan = EventRoutingPolicy.route("A", null, emptyList())
        assertTrue(plan.notifyLocally)
        assertTrue(plan.deliveries.isEmpty())
    }

    @Test fun `fallback prefers online peers excluding source and failed`() {
        val targets = FallbackPolicy.fallbackTargets("A", "B", listOf("B", "C", "D"), onlinePeerIds = setOf("D"))
        assertEquals(listOf("D"), targets)
    }

    @Test fun `fallback queues for all others when none online`() {
        val targets = FallbackPolicy.fallbackTargets("A", "B", listOf("B", "C", "D"), onlinePeerIds = emptySet())
        assertEquals(listOf("C", "D"), targets)
    }
}
