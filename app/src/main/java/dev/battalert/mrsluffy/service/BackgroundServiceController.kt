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

import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.battalert.mrsluffy.data.local.prefs.LocalPreferences
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/** Starts/stops [MonitoringService] according to the user's preference. */
@Singleton
class BackgroundServiceController @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val prefs: LocalPreferences,
) {
    /**
     * @return true if the start request was accepted. Starting from the background is refused by
     * Android 12+ except in exempt situations (boot, app visible, notification action...), so a
     * false return is expected in some callers and is not an error.
     */
    suspend fun startIfEnabled(): Boolean {
        if (!prefs.settings.first().backgroundServiceEnabled) return false
        return try {
            ContextCompat.startForegroundService(context, Intent(context, MonitoringService::class.java))
            true
        } catch (e: IllegalStateException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
                Log.i(TAG, "Foreground service start not allowed from current state")
            } else {
                Log.w(TAG, "Could not start monitoring service", e)
            }
            false
        }
    }

    /** Restart after a permission grant so the LAN node re-checks it. Only call while the app is visible. */
    suspend fun restart() {
        context.stopService(Intent(context, MonitoringService::class.java))
        startIfEnabled()
    }

    suspend fun setEnabled(enabled: Boolean) {
        prefs.setBackgroundServiceEnabled(enabled)
        if (enabled) startIfEnabled() else context.stopService(Intent(context, MonitoringService::class.java))
    }

    private companion object {
        const val TAG = "BattAlertService"
    }
}
