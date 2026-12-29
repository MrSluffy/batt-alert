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

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.battalert.mrsluffy.MainActivity
import dev.battalert.mrsluffy.R
import dev.battalert.mrsluffy.domain.model.BatteryEventType
import dev.battalert.mrsluffy.domain.model.NotificationOutcome
import javax.inject.Inject
import javax.inject.Singleton

data class AlertContent(
    val eventId: String,
    val sourceDeviceId: String,
    val sourceName: String,
    val type: BatteryEventType,
    val percentage: Int?,
    val threshold: Int?,
    val occurredAtMs: Long,
    val sound: Boolean,
    val vibrate: Boolean,
)

/** Renders charging notifications. Pure display: deciding *whether* to show is ChargingEventNotifier's job. */
@Singleton
class BatteryNotificationManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val channels: NotificationChannelManager,
) {
    private val manager = NotificationManagerCompat.from(context)

    fun canPostNotifications(): Boolean {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return granted && manager.areNotificationsEnabled()
    }

    fun show(content: AlertContent): NotificationOutcome {
        if (!canPostNotifications()) return NotificationOutcome.SUPPRESSED_NO_PERMISSION
        val channelId = if (content.type.isAlert) {
            NotificationChannelManager.AlertVariant.of(content.sound, content.vibrate).channelId
        } else {
            NotificationChannelManager.CHANNEL_DEVICE_STATUS
        }
        if (!channels.isChannelEnabled(channelId)) return NotificationOutcome.SUPPRESSED_CHANNEL_DISABLED

        val (title, text) = texts(content)
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_battalert)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSubText(content.sourceName)
            .setWhen(content.occurredAtMs)
            .setShowWhen(true)
            .setCategory(if (content.type.isAlert) NotificationCompat.CATEGORY_REMINDER else NotificationCompat.CATEGORY_STATUS)
            .setPriority(if (content.type.isAlert) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setGroup(GROUP_KEY)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setContentIntent(deviceDetailsIntent(content.sourceDeviceId))
            .build()

        return try {
            // One notification per source device: "fully charged" replaces "charging started".
            manager.notify(TAG_ALERT, content.sourceDeviceId.hashCode(), notification)
            postSummary()
            NotificationOutcome.SHOWN
        } catch (_: SecurityException) {
            NotificationOutcome.SUPPRESSED_NO_PERMISSION
        }
    }

    fun cancelFor(sourceDeviceId: String) = manager.cancel(TAG_ALERT, sourceDeviceId.hashCode())

    private fun postSummary() {
        val summary = NotificationCompat.Builder(context, NotificationChannelManager.AlertVariant.SILENT.channelId)
            .setSmallIcon(R.drawable.ic_stat_battalert)
            .setContentTitle(context.getString(R.string.app_name))
            .setGroup(GROUP_KEY)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(TAG_SUMMARY, 0, summary)
        } catch (_: SecurityException) {
            // Permission revoked between checks; the child result already reflects it.
        }
    }

    private fun texts(c: AlertContent): Pair<String, String> {
        val pct = c.percentage
        return when (c.type) {
            BatteryEventType.CHARGING_STARTED -> context.getString(R.string.notif_started_title) to
                if (pct != null) {
                    context.getString(R.string.notif_started_text, c.sourceName, pct)
                } else {
                    context.getString(R.string.notif_started_text_unknown, c.sourceName)
                }

            BatteryEventType.BATTERY_FULLY_CHARGED -> context.getString(R.string.notif_full_title) to
                context.getString(R.string.notif_threshold_text, c.sourceName, pct ?: c.threshold ?: 100)

            BatteryEventType.BATTERY_THRESHOLD_REACHED -> context.getString(R.string.notif_threshold_title, c.threshold ?: pct ?: 0) to
                context.getString(R.string.notif_threshold_text, c.sourceName, pct ?: c.threshold ?: 0)

            BatteryEventType.CHARGING_STOPPED -> context.getString(R.string.notif_stopped_title) to
                if (pct != null) {
                    context.getString(R.string.notif_stopped_text, c.sourceName, pct)
                } else {
                    context.getString(R.string.notif_stopped_text_unknown, c.sourceName)
                }
        }
    }

    private fun deviceDetailsIntent(deviceId: String): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, "$DEEP_LINK_DEVICE$deviceId".toUri(), context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            context,
            deviceId.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    companion object {
        const val DEEP_LINK_DEVICE = "battalert://device/"
        private const val GROUP_KEY = "dev.battalert.mrsluffy.ALERTS"
        private const val TAG_ALERT = "alert"
        private const val TAG_SUMMARY = "summary"
    }
}
