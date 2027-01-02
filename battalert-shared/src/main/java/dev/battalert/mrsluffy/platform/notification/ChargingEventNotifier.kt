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
package dev.battalert.mrsluffy.platform.notification

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.battalert.mrsluffy.common.R
import dev.battalert.mrsluffy.data.local.db.BattAlertDatabase
import dev.battalert.mrsluffy.data.local.db.BatteryEventEntity
import dev.battalert.mrsluffy.data.mapper.defaultSettings
import dev.battalert.mrsluffy.data.mapper.enumOr
import dev.battalert.mrsluffy.data.mapper.toDomain
import dev.battalert.mrsluffy.domain.model.BatteryEventType
import dev.battalert.mrsluffy.domain.model.NotificationOutcome
import dev.battalert.mrsluffy.domain.notification.AlertDecision
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Applies [AlertDecision] to a stored event and, if appropriate, displays it.
 * Serialized and keyed by event id, so duplicate deliveries never produce duplicate notifications.
 */
@Singleton
class ChargingEventNotifier @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: BattAlertDatabase,
    private val notifications: BatteryNotificationManager,
) {
    private val mutex = Mutex()

    /**
     * @param eventAge age on the source clock (sender `sentAt - occurredAt`, or zero for local events).
     * @return the resulting outcome; [NotificationOutcome.displayed] is reported back to the sender.
     */
    suspend fun process(eventId: String, notifyRequested: Boolean, eventAge: Duration): NotificationOutcome = mutex.withLock {
        val event = db.batteryEventDao().get(eventId) ?: return NotificationOutcome.NOT_ROUTED
        val current = enumOr(event.notificationOutcome, NotificationOutcome.NOT_ROUTED)
        val source = db.deviceDao().get(event.sourceDeviceId)
        val settings = (db.deviceSettingsDao().get(event.sourceDeviceId) ?: defaultSettings(event.sourceDeviceId)).toDomain()
        val type = enumOr(event.type, BatteryEventType.CHARGING_STARTED)

        val newerPlugged = source?.takeIf { (it.batteryObservedAt ?: Long.MIN_VALUE) > event.occurredAt }?.pluggedIn

        val decision = AlertDecision.decide(type, notifyRequested, current, settings, eventAge, newerPlugged)
        val outcome = decision ?: notifications.show(
            AlertContent(
                eventId = event.id,
                sourceDeviceId = event.sourceDeviceId,
                sourceName = source?.name ?: context.getString(R.string.unknown_device),
                type = type,
                percentage = event.percentage,
                threshold = event.threshold,
                occurredAtMs = event.occurredAt,
                sound = settings.soundEnabled,
                vibrate = settings.vibrationEnabled,
            ),
        )
        if (outcome != current) db.batteryEventDao().setOutcome(event.id, outcome.name)
        outcome
    }

    /** Convenience for events this device just recorded about itself. */
    suspend fun processLocal(event: BatteryEventEntity): NotificationOutcome =
        process(event.id, notifyRequested = true, eventAge = Duration.ZERO)
}
