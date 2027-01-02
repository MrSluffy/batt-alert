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
import dev.battalert.mrsluffy.domain.repository.SyncScheduler
import dev.battalert.mrsluffy.platform.launchAsync
import dev.battalert.mrsluffy.service.BackgroundServiceController
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Restarts monitoring after reboot or app update. BOOT_COMPLETED is an allowed context for
 * starting a connectedDevice foreground service (Android 15 only forbids other types there).
 * MY_PACKAGE_REPLACED covers updates, which otherwise leave the app stopped until opened.
 */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {

    @Inject lateinit var batteryMonitor: BatteryMonitorDataSource

    @Inject lateinit var recorder: ChargingEventRecorder

    @Inject lateinit var serviceController: BackgroundServiceController

    @Inject lateinit var syncScheduler: SyncScheduler

    @Inject @ApplicationScope
    lateinit var appScope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        launchAsync(appScope) {
            serviceController.startIfEnabled()
            withTimeoutOrNull(5_000) { batteryMonitor.current()?.let { recorder.record(it) } }
            syncScheduler.requestSync()
        }
    }
}
