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
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

/**
 * Opens one of this app's pages in system Settings. Some OEM builds lack a page, so a missing
 * activity is reported as `false` instead of crashing.
 */
private fun Context.openSettings(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
}

fun Context.openAppNotificationSettings(): Boolean =
    openSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))

fun Context.openAppDetailsSettings(): Boolean =
    openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

/** The system list of battery-optimization exemptions. BattAlert never requests the exemption itself. */
fun Context.openBatteryOptimizationSettings(): Boolean = openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))

/**
 * One "allow notifications" action for every screen. On Android 13+ it shows the runtime prompt while
 * the permission is missing; otherwise (older Android, or notifications switched off in Settings) it
 * opens the app's notification settings, which is the only place the user can fix it.
 *
 * @param isPermissionGranted current POST_NOTIFICATIONS state (always true below Android 13).
 * @param onResult called after the prompt closes so the caller can refresh its permission state.
 */
@Composable
fun rememberNotificationPermissionRequest(isPermissionGranted: Boolean, onResult: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val currentOnResult by rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { currentOnResult() }
    return {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !isPermissionGranted) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            context.openAppNotificationSettings()
        }
    }
}
