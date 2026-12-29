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
package dev.battalert.mrsluffy.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import dev.battalert.mrsluffy.MainActivity
import dev.battalert.mrsluffy.R
import dev.battalert.mrsluffy.data.charging.ChargingEventRecorder
import dev.battalert.mrsluffy.platform.battery.BatteryMonitorDataSource
import dev.battalert.mrsluffy.platform.notification.NotificationChannelManager
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

/**
 * Foreground service of type connectedDevice.
 *
 * Why it exists: without a cloud push service nothing can wake a stopped process when another
 * phone sends a LAN message, and ACTION_BATTERY_CHANGED (needed for threshold detection) can only
 * be received by a running process. This service keeps one lightweight process alive that
 * (1) listens for battery changes (event-driven, no polling) and (2) hosts the local network
 * endpoint (added by [LocalNetworkHost]). It holds no wake lock.
 *
 * The user can disable it in Settings; plug/unplug is still detected by the manifest receiver,
 * but threshold alerts and receiving alerts from other phones then require the app to be open.
 */
@AndroidEntryPoint
class MonitoringService : LifecycleService() {

    @Inject lateinit var batteryMonitor: BatteryMonitorDataSource

    @Inject lateinit var recorder: ChargingEventRecorder

    @Inject lateinit var channels: NotificationChannelManager

    @Inject lateinit var hosts: Set<@JvmSuppressWildcards LocalNetworkHost>

    private var started = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        channels.ensureChannels()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0,
        )
        if (!started) {
            started = true
            lifecycleScope.launch {
                batteryMonitor.observe()
                    // Temperature/voltage changes re-fire BATTERY_CHANGED; only level/plug state matter.
                    .distinctUntilChangedBy { Triple(it.percentage, it.status, it.source) }
                    .collect { recorder.record(it) }
            }
            hosts.forEach { it.start(lifecycleScope) }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        hosts.forEach { it.stop() }
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, NotificationChannelManager.CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_battalert)
            .setContentTitle(getString(R.string.service_title))
            .setContentText(getString(R.string.service_text))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
            .setContentIntent(open)
            .build()
    }

    private companion object {
        const val NOTIFICATION_ID = 1
    }
}

/** A component whose lifetime is bound to the monitoring service (e.g. the LAN server). */
interface LocalNetworkHost {
    fun start(scope: kotlinx.coroutines.CoroutineScope)
    fun stop()
}
