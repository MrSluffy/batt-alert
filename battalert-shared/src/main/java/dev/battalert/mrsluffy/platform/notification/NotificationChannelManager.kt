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

import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.battalert.mrsluffy.common.R
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Notification channels. On Android 8+ sound and vibration are properties of the channel and
 * cannot be overridden per notification, so per-device sound/vibration preferences select one of
 * four Charging Alerts channels. Users can still fine-tune each one in system settings.
 */
@Singleton
class NotificationChannelManager @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    fun ensureChannels() {
        manager.createNotificationChannelGroup(
            NotificationChannelGroup(GROUP_ALERTS, context.getString(R.string.channel_group_alerts)),
        )
        val alerts = AlertVariant.entries.map { v ->
            NotificationChannel(v.channelId, context.getString(v.nameRes), NotificationManager.IMPORTANCE_HIGH).apply {
                group = GROUP_ALERTS
                description = context.getString(R.string.channel_alerts_desc)
                enableVibration(v.vibrate)
                if (!v.sound) setSound(null, null)
                setShowBadge(true)
            }
        }
        val status = NotificationChannel(
            CHANNEL_DEVICE_STATUS,
            context.getString(R.string.channel_status),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = context.getString(R.string.channel_status_desc) }
        val general = NotificationChannel(
            CHANNEL_GENERAL,
            context.getString(R.string.channel_general),
            NotificationManager.IMPORTANCE_LOW,
        ).apply { description = context.getString(R.string.channel_general_desc) }
        val service = NotificationChannel(
            CHANNEL_SERVICE,
            context.getString(R.string.channel_service),
            NotificationManager.IMPORTANCE_MIN,
        ).apply {
            description = context.getString(R.string.channel_service_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannels(
            buildList {
                addAll(alerts)
                add(status)
                add(general)
                add(service)
            },
        )
    }

    fun isChannelEnabled(channelId: String): Boolean =
        manager.getNotificationChannel(channelId)?.importance != NotificationManager.IMPORTANCE_NONE &&
            manager.getNotificationChannelGroup(GROUP_ALERTS)?.isBlocked != true

    enum class AlertVariant(val channelId: String, val sound: Boolean, val vibrate: Boolean, val nameRes: Int) {
        SOUND_VIBRATE("alerts_sound_vibrate", true, true, R.string.channel_alerts_sv),
        SOUND_ONLY("alerts_sound", true, false, R.string.channel_alerts_s),
        VIBRATE_ONLY("alerts_vibrate", false, true, R.string.channel_alerts_v),
        SILENT("alerts_silent", false, false, R.string.channel_alerts_silent),
        ;

        companion object {
            fun of(sound: Boolean, vibrate: Boolean) = entries.first { it.sound == sound && it.vibrate == vibrate }
        }
    }

    companion object {
        const val GROUP_ALERTS = "charging_alerts"
        const val CHANNEL_DEVICE_STATUS = "device_status"
        const val CHANNEL_GENERAL = "general"
        const val CHANNEL_SERVICE = "background_service"
    }
}
