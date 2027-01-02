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
package dev.battalert.mrsluffy.domain.charging

import dev.battalert.mrsluffy.domain.model.BatteryEventType.BATTERY_FULLY_CHARGED
import dev.battalert.mrsluffy.domain.model.BatteryEventType.BATTERY_THRESHOLD_REACHED
import dev.battalert.mrsluffy.domain.model.BatteryEventType.CHARGING_STARTED
import dev.battalert.mrsluffy.domain.model.BatteryEventType.CHARGING_STOPPED
import dev.battalert.mrsluffy.domain.model.BatteryHealth
import dev.battalert.mrsluffy.domain.model.BatteryState
import dev.battalert.mrsluffy.domain.model.ChargingSource
import dev.battalert.mrsluffy.domain.model.ChargingStatus
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChargingSessionTrackerTest {

    private var counter = 0
    private val tracker = ChargingSessionTracker(newSessionId = { "s${++counter}" })
    private var state = TrackerState()
    private var clockSec = 1_000L

    private fun feed(
        pct: Int?,
        plugged: Boolean,
        status: ChargingStatus = if (plugged) ChargingStatus.CHARGING else ChargingStatus.DISCHARGING,
        thresholds: Set<Int> = setOf(100),
        advanceSec: Long = 10,
    ) = run {
        clockSec += advanceSec
        val input = BatteryState(
            percentage = pct,
            status = status,
            source = if (plugged) ChargingSource.AC else ChargingSource.NONE,
            temperatureCelsius = null,
            health = BatteryHealth.GOOD,
            timestamp = Instant.ofEpochSecond(clockSec),
        )
        tracker.process(state, input, thresholds).also { state = it.state }.events
    }

    @Test fun `plugging in emits charging started once`() {
        assertTrue(feed(40, plugged = false).isEmpty())
        val e = feed(42, plugged = true)
        assertEquals(listOf(CHARGING_STARTED), e.map { it.type })
        assertEquals(42, e.single().percentage)
        assertTrue(feed(43, plugged = true).isEmpty())
        assertTrue(feed(43, plugged = true).isEmpty())
    }

    @Test fun `threshold fires once and not again while staying at 100`() {
        feed(98, plugged = true)
        assertTrue(feed(99, plugged = true).isEmpty())
        assertEquals(listOf(BATTERY_FULLY_CHARGED), feed(100, plugged = true).map { it.type })
        repeat(5) { assertTrue(feed(100, plugged = true, status = ChargingStatus.FULL).isEmpty()) }
    }

    @Test fun `percentage jump past several thresholds emits only the highest`() {
        feed(70, plugged = true)
        val e = feed(92, plugged = true, thresholds = setOf(80, 90, 100))
        assertEquals(1, e.size)
        assertEquals(BATTERY_THRESHOLD_REACHED, e.single().type)
        assertEquals(90, e.single().threshold)
        assertTrue(feed(95, plugged = true, thresholds = setOf(80, 90, 100)).isEmpty())
        assertEquals(100, feed(100, plugged = true, thresholds = setOf(80, 90, 100)).single().threshold)
    }

    @Test fun `new session after grace resets thresholds`() {
        val first = feed(99, plugged = true).single().sessionId
        feed(100, plugged = true)
        assertEquals(listOf(CHARGING_STOPPED), feed(100, plugged = false).map { it.type })
        val restart = feed(100, plugged = true, advanceSec = 600)
        assertEquals(listOf(CHARGING_STARTED, BATTERY_FULLY_CHARGED), restart.map { it.type })
        assertNotEquals(first, restart.first().sessionId)
    }

    @Test fun `quick reconnect resumes session without duplicate alerts`() {
        val session = feed(60, plugged = true).single().sessionId
        feed(80, plugged = true, thresholds = setOf(80))
        feed(80, plugged = false, advanceSec = 5)
        val back = feed(80, plugged = true, thresholds = setOf(80), advanceSec = 20)
        assertTrue("no started/threshold duplicates", back.isEmpty())
        assertEquals(session, state.sessionId)
    }

    @Test fun `older snapshot is ignored`() {
        feed(50, plugged = true)
        val before = state
        clockSec -= 100
        assertTrue(feed(51, plugged = false, advanceSec = 0).isEmpty())
        assertEquals(before, state)
    }

    @Test fun `unknown percentage does not trigger thresholds`() {
        feed(null, plugged = true)
        assertTrue(feed(null, plugged = true).isEmpty())
        assertEquals(BATTERY_FULLY_CHARGED, feed(100, plugged = true).single().type)
    }

    @Test fun `plugged but not charging due to charge limit keeps session`() {
        feed(79, plugged = true)
        val e = feed(80, plugged = true, status = ChargingStatus.NOT_CHARGING, thresholds = setOf(80))
        assertEquals(80, e.single().threshold)
        assertTrue(state.pluggedIn)
    }

    @Test fun `FULL status at 99 counts as fully charged`() {
        feed(97, plugged = true)
        assertEquals(BATTERY_FULLY_CHARGED, feed(99, plugged = true, status = ChargingStatus.FULL).single().type)
    }

    @Test fun `plugging in above threshold alerts immediately`() {
        val e = feed(95, plugged = true, thresholds = setOf(90))
        assertEquals(listOf(CHARGING_STARTED, BATTERY_THRESHOLD_REACHED), e.map { it.type })
    }
}
