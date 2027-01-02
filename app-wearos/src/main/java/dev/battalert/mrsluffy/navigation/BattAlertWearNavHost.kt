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
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.wear.compose.navigation3.rememberSwipeDismissableSceneStrategy
import dev.battalert.mrsluffy.feature.activity.WearActivityScreen
import dev.battalert.mrsluffy.feature.dashboard.WearDashboardRoute
import dev.battalert.mrsluffy.feature.devices.WearDeviceDetailRoute
import dev.battalert.mrsluffy.feature.licenses.WearAppLicenseScreen
import dev.battalert.mrsluffy.feature.licenses.WearLicensesRoute
import dev.battalert.mrsluffy.feature.pairing.WearPairingRoute
import dev.battalert.mrsluffy.feature.settings.WearSettingsRoute
import kotlinx.serialization.Serializable

@Serializable data object DashboardKey : NavKey

@Serializable data object SettingsKey : NavKey

@Serializable data object PairingKey : NavKey

@Serializable data object ActivityKey : NavKey

@Serializable data class DeviceDetailKey(val deviceId: String) : NavKey

@Serializable data object LicensesKey : NavKey

@Serializable data object AppLicenseKey : NavKey

@Composable
fun BattAlertWearNavHost(deepLinkDeviceId: String?, onConsumeDeepLink: () -> Unit) {
    val backStack = rememberNavBackStack(DashboardKey)
    val currentOnConsumeDeepLink by rememberUpdatedState(onConsumeDeepLink)

    LaunchedEffect(deepLinkDeviceId) {
        val id = deepLinkDeviceId ?: return@LaunchedEffect
        backStack.retainAll { it == DashboardKey }
        if (backStack.isEmpty()) backStack.add(DashboardKey)
        backStack.add(DeviceDetailKey(id))
        currentOnConsumeDeepLink()
    }

    val back: () -> Unit = { if (backStack.size > 1) backStack.removeLastOrNull() }
    val swipeDismissableSceneStrategy = rememberSwipeDismissableSceneStrategy<NavKey>()

    NavDisplay(
        backStack = backStack,
        onBack = back,
        sceneStrategies = listOf(swipeDismissableSceneStrategy),
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<DashboardKey> {
                WearDashboardRoute(
                    onOpenSettings = { backStack.add(SettingsKey) },
                    onOpenDevice = { backStack.add(DeviceDetailKey(it)) },
                    onOpenPairing = { backStack.add(PairingKey) },
                    onOpenActivity = { backStack.add(ActivityKey) },
                )
            }
            entry<SettingsKey> {
                WearSettingsRoute(
                    onOpenLicenses = { backStack.add(LicensesKey) },
                    onOpenAppLicense = { backStack.add(AppLicenseKey) },
                )
            }
            entry<LicensesKey> { WearLicensesRoute() }
            entry<AppLicenseKey> { WearAppLicenseScreen() }
            entry<PairingKey> { WearPairingRoute(onDone = back) }
            entry<ActivityKey> { WearActivityScreen() }
            entry<DeviceDetailKey> { key -> WearDeviceDetailRoute(deviceId = key.deviceId, onBack = back) }
        },
    )
}
