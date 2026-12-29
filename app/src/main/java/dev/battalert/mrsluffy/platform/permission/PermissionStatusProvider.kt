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
package dev.battalert.mrsluffy.platform.permission

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.battalert.mrsluffy.platform.network.LocalNetworkPermission
import dev.battalert.mrsluffy.platform.notification.NotificationChannelManager
import javax.inject.Inject

data class PermissionSnapshot(
    val notificationsRequired: Boolean,
    val notificationsGranted: Boolean,
    /** All Charging Alerts channels disabled by the user. */
    val alertChannelsBlocked: Boolean,
    val localNetworkRequired: Boolean,
    val localNetworkGranted: Boolean,
    val ignoringBatteryOptimizations: Boolean,
) {
    val canAlert: Boolean get() = notificationsGranted && !alertChannelsBlocked
}

/** Read-only permission state for ViewModels, so they never touch Context. */
class PermissionStatusProvider @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val localNetwork: LocalNetworkPermission,
    private val channels: NotificationChannelManager,
) {
    fun snapshot(): PermissionSnapshot {
        val notifRequired = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val notifGranted = (
            !notifRequired ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            ) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        val blocked = NotificationChannelManager.AlertVariant.entries.none { channels.isChannelEnabled(it.channelId) }
        val power = context.getSystemService(PowerManager::class.java)
        return PermissionSnapshot(
            notificationsRequired = notifRequired,
            notificationsGranted = notifGranted,
            alertChannelsBlocked = blocked,
            localNetworkRequired = localNetwork.isRequired,
            localNetworkGranted = localNetwork.isGranted(),
            ignoringBatteryOptimizations = power.isIgnoringBatteryOptimizations(context.packageName),
        )
    }

    fun hasCamera(): Boolean = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
}
