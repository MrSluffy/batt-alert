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

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import dev.battalert.mrsluffy.data.local.prefs.ThemePreference
import dev.battalert.mrsluffy.designsystem.BattAlertTheme
import dev.battalert.mrsluffy.domain.model.DeviceIdentifiers
import dev.battalert.mrsluffy.navigation.BattAlertNavHost
import dev.battalert.mrsluffy.platform.notification.BatteryNotificationManager
import kotlinx.coroutines.flow.MutableStateFlow

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    /** Device id from a notification deep link, consumed by the nav host. */
    private val deepLinkDevice = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val dark = when (settings?.theme) {
                ThemePreference.LIGHT -> false
                ThemePreference.DARK -> true
                else -> isSystemInDarkTheme()
            }
            LifecycleStartEffect(Unit) {
                viewModel.onAppStarted()
                onStopOrDispose { viewModel.onAppStopped() }
            }
            BattAlertTheme(darkTheme = dark, dynamicColor = settings?.dynamicColor ?: true) {
                val link by deepLinkDevice.collectAsStateWithLifecycle()
                BattAlertNavHost(deepLinkDeviceId = link, onConsumeDeepLink = { deepLinkDevice.value = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Accepts only our own scheme and a UUID-shaped id; anything else is ignored. */
    private fun handleIntent(intent: Intent?) {
        val data = intent?.data?.toString() ?: return
        if (!data.startsWith(BatteryNotificationManager.DEEP_LINK_DEVICE)) return
        val id = data.removePrefix(BatteryNotificationManager.DEEP_LINK_DEVICE)
        if (DeviceIdentifiers.isDeviceId(id)) deepLinkDevice.value = id
    }
}
