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
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.battalert.mrsluffy.data.charging.ChargingEventRecorder
import dev.battalert.mrsluffy.data.local.db.BattAlertDatabase
import dev.battalert.mrsluffy.data.local.db.DeviceEntity
import dev.battalert.mrsluffy.data.local.prefs.LocalPreferences
import dev.battalert.mrsluffy.data.mapper.defaultSettings
import dev.battalert.mrsluffy.data.mapper.toDto
import dev.battalert.mrsluffy.data.network.LocalEndpointState
import dev.battalert.mrsluffy.data.network.PeerLinkTracker
import dev.battalert.mrsluffy.data.remote.PeerContext
import dev.battalert.mrsluffy.data.remote.protocol.Ack
import dev.battalert.mrsluffy.data.remote.protocol.AckResult
import dev.battalert.mrsluffy.data.remote.protocol.BatteryEventBody
import dev.battalert.mrsluffy.data.remote.protocol.BatterySnapshotDto
import dev.battalert.mrsluffy.data.remote.protocol.DeviceInfoDto
import dev.battalert.mrsluffy.data.remote.protocol.Envelope
import dev.battalert.mrsluffy.data.remote.protocol.PingBody
import dev.battalert.mrsluffy.data.remote.protocol.Pong
import dev.battalert.mrsluffy.data.remote.protocol.StatusBody
import dev.battalert.mrsluffy.data.repository.DefaultDeviceRepository
import dev.battalert.mrsluffy.data.repository.DefaultGroupRepository
import dev.battalert.mrsluffy.data.sync.OutboxFactory
import dev.battalert.mrsluffy.data.sync.OutboxKind
import dev.battalert.mrsluffy.data.sync.PeerMessageHandler
import dev.battalert.mrsluffy.data.sync.ReplicationMerger
import dev.battalert.mrsluffy.data.sync.StatusBodyFactory
import dev.battalert.mrsluffy.domain.model.BatteryEventType
import dev.battalert.mrsluffy.domain.model.BatteryHealth
import dev.battalert.mrsluffy.domain.model.BatteryState
import dev.battalert.mrsluffy.domain.model.ChargingSource
import dev.battalert.mrsluffy.domain.model.ChargingStatus
import dev.battalert.mrsluffy.domain.model.NotificationOutcome
import dev.battalert.mrsluffy.domain.repository.SyncScheduler
import dev.battalert.mrsluffy.domain.sync.HybridClock
import dev.battalert.mrsluffy.platform.device.DeviceInfoProvider
import dev.battalert.mrsluffy.platform.notification.BatteryNotificationManager
import dev.battalert.mrsluffy.platform.notification.ChargingEventNotifier
import dev.battalert.mrsluffy.platform.notification.NotificationChannelManager
import dev.battalert.mrsluffy.platform.notification.NotificationIntentFactory
import dev.battalert.mrsluffy.platform.security.IdentityKeyManager
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private class TestClock(var now: Instant) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId?): Clock = this
    override fun instant(): Instant = now
}

@RunWith(AndroidJUnit4::class)
class ChargingFlowTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = TestClock(Instant.ofEpochSecond(1_800_000_000))
    private lateinit var db: BattAlertDatabase
    private lateinit var deviceRepo: DefaultDeviceRepository
    private lateinit var groupRepo: DefaultGroupRepository
    private lateinit var recorder: ChargingEventRecorder
    private lateinit var handler: PeerMessageHandler
    private var syncRequests = 0
    private val peerId = UUID.randomUUID().toString()
    private val peerFingerprint = "ab".repeat(32)

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, BattAlertDatabase::class.java).build()
        val prefs = LocalPreferences(
            PreferenceDataStoreFactory.create(produceFile = { File(context.cacheDir, "test-${UUID.randomUUID()}.preferences_pb") }),
        )
        val hlc = HybridClock(clock::millis)
        val outbox = OutboxFactory(clock)
        val sync = SyncScheduler { syncRequests++ }
        deviceRepo = DefaultDeviceRepository(db, prefs, DeviceInfoProvider(context), IdentityKeyManager(), hlc, outbox, sync, clock)
        groupRepo = DefaultGroupRepository(db, deviceRepo, hlc, outbox, sync)
        val channels = NotificationChannelManager(context).also { it.ensureChannels() }
        val intentFactory = object : NotificationIntentFactory {
            override fun deviceDetailsIntent(deviceId: String) = android.app.PendingIntent.getActivity(
                context,
                0,
                android.content.Intent(),
                android.app.PendingIntent.FLAG_IMMUTABLE,
            )

            override fun openAppIntent() = android.app.PendingIntent.getActivity(
                context,
                0,
                android.content.Intent(),
                android.app.PendingIntent.FLAG_IMMUTABLE,
            )
        }
        val notifier = ChargingEventNotifier(context, db, BatteryNotificationManager(context, channels, intentFactory))
        val statusFactory = StatusBodyFactory(db, LocalEndpointState())
        recorder = ChargingEventRecorder(db, deviceRepo, groupRepo, outbox, statusFactory, notifier, sync, clock)
        handler = PeerMessageHandler(
            db, deviceRepo, ReplicationMerger(db, hlc, clock), {
                error("pairing not used")
            }, notifier, PeerLinkTracker(clock), sync, statusFactory, clock,
        )
    }

    @After fun tearDown() = db.close()

    private suspend fun addPeer() {
        db.deviceDao().upsert(
            DeviceEntity(
                id = peerId, name = "Phone B", nameVersion = 0, manufacturer = "Google", model = "Pixel", androidVersion = "15",
                isSelf = false, keyFingerprint = peerFingerprint, batteryPercentage = null, chargingStatus = "UNKNOWN",
                chargingSource = "UNKNOWN", pluggedIn = false, batteryObservedAt = null, batteryUpdatedAt = null,
                lastSeenAt = null, lastHost = null, lastPort = null, pairedAt = 0, memberVersion = 1, removedVersion = null,
            ),
        )
        db.deviceSettingsDao().upsert(defaultSettings(peerId))
    }

    private fun state(pct: Int, plugged: Boolean, full: Boolean = false): BatteryState {
        clock.now = clock.now.plusSeconds(30)
        return BatteryState(
            percentage = pct,
            status = when {
                full -> ChargingStatus.FULL
                plugged -> ChargingStatus.CHARGING
                else -> ChargingStatus.DISCHARGING
            },
            source = if (plugged) ChargingSource.AC else ChargingSource.NONE,
            temperatureCelsius = 30f,
            health = BatteryHealth.GOOD,
            timestamp = clock.now,
        )
    }

    @Test fun chargingSessionRoutesAlertsToActivePeerExactlyOnce() = runBlocking {
        deviceRepo.ensureSelf()
        addPeer()
        groupRepo.setActiveDevice(peerId)

        assertTrue(recorder.record(state(40, plugged = false)).isEmpty())
        assertEquals(listOf(BatteryEventType.CHARGING_STARTED), recorder.record(state(42, plugged = true)).map { it.type })
        assertTrue(recorder.record(state(42, plugged = true)).isEmpty())
        assertTrue(recorder.record(state(99, plugged = true)).isEmpty())
        assertEquals(
            listOf(BatteryEventType.BATTERY_FULLY_CHARGED),
            recorder.record(state(100, plugged = true, full = true)).map {
                it.type
            },
        )
        assertTrue("staying at 100% must not re-alert", recorder.record(state(100, plugged = true, full = true)).isEmpty())

        val rows = db.outboxDao().pendingFor(peerId)
        val events = rows.filter { it.kind == OutboxKind.EVENT.name }
        assertEquals(2, events.size)
        assertTrue("active peer is asked to notify", events.all { it.notify })
        assertTrue("coalesced status row exists", rows.count { it.kind == OutboxKind.STATUS.name } == 1)
        val local = db.batteryEventDao().get(events.first().messageId)!!
        assertEquals("not shown on the charging phone", NotificationOutcome.NOT_ROUTED.name, local.notificationOutcome)
        assertTrue(syncRequests > 0)
    }

    @Test fun selfActiveAlertsLocally() = runBlocking {
        val self = deviceRepo.ensureSelf()
        recorder.record(state(50, plugged = false))
        val started = recorder.record(state(51, plugged = true)).single()
        val outcome = db.batteryEventDao().get(started.id)!!.notificationOutcome
        // Without POST_NOTIFICATIONS granted to the test app, the outcome records why it was not shown.
        assertTrue(outcome in setOf(NotificationOutcome.SHOWN.name, NotificationOutcome.SUPPRESSED_NO_PERMISSION.name))
        assertEquals(self.id, started.sourceDeviceId)
    }

    @Test fun inboundEventIsDeduplicatedAndSpoofingRejected() = runBlocking {
        val self = deviceRepo.ensureSelf()
        addPeer()
        val eventId = UUID.randomUUID().toString()
        val body = BatteryEventBody(eventId, "BATTERY_FULLY_CHARGED", 100, "FULL", "s1", 100, clock.millis(), notify = true)
        val env =
            Envelope(messageId = eventId, sourceDeviceId = peerId, destinationDeviceId = self.id, sentAtMs = clock.millis(), body = body)
        val peer = PeerContext(peerFingerprint, "192.168.1.7")

        val first = handler.handle(peer, env) as Ack
        val again = handler.handle(peer, env) as Ack
        assertEquals(AckResult.ACCEPTED, first.result)
        assertEquals(AckResult.DUPLICATE, again.result)
        assertEquals("retransmission reports the same display result", first.displayed, again.displayed)
        assertEquals(100, db.deviceDao().get(peerId)!!.batteryPercentage)
        assertEquals("192.168.1.7", db.deviceDao().get(peerId)!!.lastHost)

        val unknownKey = handler.handle(PeerContext("cd".repeat(32), null), env) as Ack
        assertEquals(PeerMessageHandler.NOT_PAIRED, unknownKey.reason)
        val spoofedSource = handler.handle(peer, env.copy(sourceDeviceId = UUID.randomUUID().toString())) as Ack
        assertEquals(AckResult.REJECTED, spoofedSource.result)
    }

    @Test fun staleEventDeliveredLateIsRecordedButNotAlerted() = runBlocking {
        val self = deviceRepo.ensureSelf()
        addPeer()
        val eventId = UUID.randomUUID().toString()
        val occurred = clock.millis() - 3 * 3600_000L // three hours ago on the sender's clock
        val body = BatteryEventBody(eventId, "CHARGING_STARTED", 20, "CHARGING", "s2", null, occurred, notify = true)
        val env =
            Envelope(messageId = eventId, sourceDeviceId = peerId, destinationDeviceId = self.id, sentAtMs = clock.millis(), body = body)
        val ack = handler.handle(PeerContext(peerFingerprint, null), env) as Ack
        assertEquals(AckResult.ACCEPTED, ack.result)
        assertEquals(false, ack.displayed)
        assertEquals(NotificationOutcome.SUPPRESSED_EXPIRED.name, db.batteryEventDao().get(eventId)!!.notificationOutcome)
    }

    @Test fun pingIsAnsweredWithOwnStatusAndAppliesPeerStatus() = runBlocking {
        val self = deviceRepo.ensureSelf()
        addPeer()
        recorder.record(state(64, plugged = false))
        val peerStatus = StatusBody(
            device = DeviceInfoDto(peerId, "Phone B", 0, "Google", "Pixel", "15", peerFingerprint, 1),
            battery = BatterySnapshotDto(77, "DISCHARGING", "NONE", false, clock.millis()),
            group = db.groupStateDao().get()!!.toDto(),
            settings = emptyList(),
            members = emptyList(),
            listenPort = 48231,
        )
        val env =
            Envelope(
                messageId = "p1",
                sourceDeviceId = peerId,
                destinationDeviceId = self.id,
                sentAtMs = clock.millis(),
                body = PingBody(peerStatus),
            )
        val pong = handler.handle(PeerContext(peerFingerprint, "192.168.1.9"), env) as Pong
        val pongStatus = requireNotNull(pong.status)
        assertEquals(self.id, pongStatus.device.id)
        assertEquals(64, requireNotNull(pongStatus.battery).percentage)
        val stored = db.deviceDao().get(peerId)!!
        assertEquals(77, stored.batteryPercentage)
        assertEquals("192.168.1.9", stored.lastHost)
        assertEquals(48231, stored.lastPort)
    }
}
