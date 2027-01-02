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
package dev.battalert.mrsluffy.platform.battery

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import dev.battalert.mrsluffy.data.charging.ChargingEventRecorder
import dev.battalert.mrsluffy.di.ApplicationScope
import dev.battalert.mrsluffy.domain.model.ChargingSource
import dev.battalert.mrsluffy.domain.model.ChargingStatus
import dev.battalert.mrsluffy.platform.launchAsync
import dev.battalert.mrsluffy.service.BackgroundServiceController
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Manifest receiver for ACTION_POWER_CONNECTED / ACTION_POWER_DISCONNECTED. These are among the
 * few implicit broadcasts still delivered to manifest receivers, so plug/unplug is detected even
 * when the process is not running. Work is short: persist the event, then let sync deliver it.
 */
@AndroidEntryPoint
class PowerConnectionReceiver : BroadcastReceiver() {

    @Inject lateinit var batteryMonitor: BatteryMonitorDataSource

    @Inject lateinit var recorder: ChargingEventRecorder

    @Inject lateinit var serviceController: BackgroundServiceController

    @Inject @ApplicationScope
    lateinit var appScope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val connected = when (intent.action) {
            Intent.ACTION_POWER_CONNECTED -> true
            Intent.ACTION_POWER_DISCONNECTED -> false
            else -> return
        }
        launchAsync(appScope) {
            withTimeoutOrNull(RECEIVER_BUDGET_MS) {
                val current = batteryMonitor.current() ?: return@withTimeoutOrNull
                // The sticky BATTERY_CHANGED can lag the power broadcast; the action is authoritative.
                val state = when {
                    connected && current.isPluggedIn != true ->
                        current.copy(status = ChargingStatus.CHARGING, source = ChargingSource.UNKNOWN)

                    !connected && current.isPluggedIn != false ->
                        current.copy(status = ChargingStatus.DISCHARGING, source = ChargingSource.NONE)

                    else -> current
                }
                recorder.record(state)
            }
            // Best effort: if the service was killed, try to bring it back for threshold tracking.
            serviceController.startIfEnabled()
        }
    }

    private companion object {
        /** goAsync gives ~10 s; stay well inside it. */
        const val RECEIVER_BUDGET_MS = 7_000L
    }
}
