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
package dev.battalert.mrsluffy

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.battalert.mrsluffy.data.local.db.BattAlertDatabase
import dev.battalert.mrsluffy.data.local.db.BatteryEventEntity
import dev.battalert.mrsluffy.data.local.db.DeviceEntity
import dev.battalert.mrsluffy.data.remote.protocol.OfflineBody
import dev.battalert.mrsluffy.data.sync.OutboxFactory
import dev.battalert.mrsluffy.data.sync.OutboxKind
import dev.battalert.mrsluffy.data.sync.OutboxState
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    private lateinit var db: BattAlertDatabase
    private val clock = Clock.fixed(Instant.ofEpochSecond(1_800_000_000), ZoneOffset.UTC)
    private val factory = OutboxFactory(clock)

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), BattAlertDatabase::class.java).build()
    }

    @After fun tearDown() = db.close()

    private fun peer(id: String, removed: Long? = null) = DeviceEntity(
        id = id, name = id, nameVersion = 0, manufacturer = "m", model = "x", androidVersion = "15", isSelf = false,
        keyFingerprint = id.repeat(64).take(64), batteryPercentage = null, chargingStatus = "UNKNOWN", chargingSource = "UNKNOWN",
        pluggedIn = false, batteryObservedAt = null, batteryUpdatedAt = null, lastSeenAt = null, lastHost = null, lastPort = null,
        pairedAt = 0, memberVersion = 1, removedVersion = removed,
    )

    @Test fun duplicateEventInsertIsIgnored() = runBlocking {
        val e = BatteryEventEntity("e1", "a", "CHARGING_STARTED", 40, "CHARGING", "s", null, 1, 2, "PENDING")
        assertTrue(db.batteryEventDao().insert(e) != -1L)
        assertEquals(-1L, db.batteryEventDao().insert(e.copy(notificationOutcome = "SHOWN")))
        assertEquals("PENDING", db.batteryEventDao().get("e1")!!.notificationOutcome)
    }

    @Test fun olderBatterySnapshotDoesNotOverwriteNewer() = runBlocking {
        db.deviceDao().upsert(peer("a"))
        db.deviceDao().updateBattery("a", 80, "CHARGING", "AC", true, observedAt = 200, updatedAt = 1)
        val changed = db.deviceDao().updateBattery("a", 50, "DISCHARGING", "NONE", false, observedAt = 100, updatedAt = 2)
        assertEquals(0, changed)
        assertEquals(80, db.deviceDao().get("a")!!.batteryPercentage)
    }

    @Test fun tombstonesAreHiddenFromMembership() = runBlocking {
        db.deviceDao().upsert(peer("a"))
        db.deviceDao().upsert(peer("b", removed = 5))
        assertEquals(listOf("a"), db.deviceDao().getPeers().map { it.id })
        assertEquals(listOf("b"), db.deviceDao().getTombstones().map { it.id })
        assertNull(db.deviceDao().getByFingerprint(peer("b").keyFingerprint!!))
    }

    @Test fun ackForStalePayloadDoesNotOverwriteCoalescedStatus() = runBlocking {
        val first = factory.rows(listOf("a"), OfflineBody, OutboxKind.STATUS, Duration.ofHours(1), messageId = "status").single()
        db.outboxDao().upsert(first)
        // A newer status replaced the row while the old one was in flight.
        db.outboxDao().upsert(first.copy(payload = first.payload + " "))
        val applied = db.outboxDao().updateDelivery(
            "status", "a", sentPayload = first.payload, sentNotify = false, state = OutboxState.DELIVERED.name,
            attempts = 1, nextAttemptAt = 0, lastAttemptAt = 0, deliveredAt = 0, peerDisplayed = null, lastError = null,
        )
        assertEquals(0, applied)
        assertEquals(OutboxState.PENDING.name, db.outboxDao().get("status", "a")!!.state)
    }

    @Test fun undeliveredAlertBecomesFallbackCandidateAfterDelay() = runBlocking {
        val row = factory.rows(listOf("b"), OfflineBody, OutboxKind.EVENT, Duration.ofHours(1), messageId = "e1", notifyFor = {
            true
        }).single()
        db.outboxDao().upsert(row)
        val now = clock.millis()
        assertTrue(db.outboxDao().fallbackCandidates(createdBefore = now - 60_000, now = now).isEmpty())
        assertEquals(1, db.outboxDao().fallbackCandidates(createdBefore = now, now = now).size)
        db.outboxDao().markFallbackTriggered("e1", "b")
        assertTrue(db.outboxDao().fallbackCandidates(createdBefore = now, now = now).isEmpty())
    }
}
