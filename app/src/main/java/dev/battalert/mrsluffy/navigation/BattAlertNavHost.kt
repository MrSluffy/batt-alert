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
package dev.battalert.mrsluffy.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import dev.battalert.mrsluffy.designsystem.BattAlertMotion
import dev.battalert.mrsluffy.feature.activity.ActivityScreen
import dev.battalert.mrsluffy.feature.dashboard.DashboardRoute
import dev.battalert.mrsluffy.feature.devices.DeviceDetailRoute
import dev.battalert.mrsluffy.feature.licenses.AppLicenseScreen
import dev.battalert.mrsluffy.feature.licenses.LicensesRoute
import dev.battalert.mrsluffy.feature.pairing.PairingRoute
import dev.battalert.mrsluffy.feature.settings.SettingsScreen
import kotlinx.serialization.Serializable

@Serializable data object DashboardKey : NavKey

@Serializable data object SettingsKey : NavKey

@Serializable data object PairingKey : NavKey

@Serializable data object ActivityKey : NavKey

@Serializable data class DeviceDetailKey(val deviceId: String) : NavKey

@Serializable data object LicensesKey : NavKey

@Serializable data object AppLicenseKey : NavKey

@Composable
fun BattAlertNavHost(deepLinkDeviceId: String?, onConsumeDeepLink: () -> Unit) {
    val backStack = rememberNavBackStack(DashboardKey)
    // The effect is keyed on the link only; always call the latest callback without restarting it.
    val currentOnConsumeDeepLink by rememberUpdatedState(onConsumeDeepLink)

    LaunchedEffect(deepLinkDeviceId) {
        val id = deepLinkDeviceId ?: return@LaunchedEffect
        // Notification tap: show that phone's details on top of the dashboard.
        backStack.retainAll { it == DashboardKey }
        if (backStack.isEmpty()) backStack.add(DashboardKey)
        backStack.add(DeviceDetailKey(id))
        currentOnConsumeDeepLink()
    }

    val back: () -> Unit = { if (backStack.size > 1) backStack.removeLastOrNull() }

    val density = LocalDensity.current

    NavDisplay(
        backStack = backStack,
        onBack = back,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        // MD3 shared-axis X; predictive back (system back swipe) previews the same motion.
        transitionSpec = { BattAlertMotion.forward(density) },
        popTransitionSpec = { BattAlertMotion.backward(density) },
        predictivePopTransitionSpec = { BattAlertMotion.backward(density) },
        entryProvider = entryProvider {
            entry<DashboardKey> {
                DashboardRoute(
                    onOpenSettings = { backStack.add(SettingsKey) },
                    onOpenDevice = { backStack.add(DeviceDetailKey(it)) },
                    onOpenPairing = { backStack.add(PairingKey) },
                    onOpenActivity = { backStack.add(ActivityKey) },
                )
            }
            entry<SettingsKey> {
                SettingsScreen(
                    onBack = back,
                    onOpenLicenses = { backStack.add(LicensesKey) },
                    onOpenAppLicense = { backStack.add(AppLicenseKey) },
                )
            }
            entry<LicensesKey> { LicensesRoute(onBack = back) }
            entry<AppLicenseKey> { AppLicenseScreen(onBack = back) }
            entry<PairingKey> { PairingRoute(onBack = back) }
            entry<ActivityKey> { ActivityScreen(onBack = back) }
            entry<DeviceDetailKey> { key -> DeviceDetailRoute(deviceId = key.deviceId, onBack = back) }
        },
    )
}
