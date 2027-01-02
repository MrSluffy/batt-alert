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
package dev.battalert.mrsluffy.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import dev.battalert.mrsluffy.domain.model.Thresholds
import dev.battalert.mrsluffy.platform.network.LocalNetworkPermission
import dev.battalert.mrsluffy.ui.components.CenteredProgress
import dev.battalert.mrsluffy.ui.components.rememberNotificationPermissionRequest
import dev.battalert.mrsluffy.wearos.BuildConfig
import dev.battalert.mrsluffy.wearos.R

private val THRESHOLDS = Thresholds.allowed
private val FALLBACK_DELAYS = listOf(1, 2, 3, 5, 10)

@Composable
fun WearSettingsRoute(
    onOpenLicenses: () -> Unit,
    onOpenAppLicense: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberScalingLazyListState()
    var showThresholdDialog by rememberSaveable { mutableStateOf(false) }
    var showFallbackDelayDialog by rememberSaveable { mutableStateOf(false) }
    var showLeaveConfirm by rememberSaveable { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        viewModel.refreshPermissions()
        onPauseOrDispose { }
    }

    val requestNotifications = rememberNotificationPermissionRequest(
        isPermissionGranted = state?.permissions?.notificationsGranted == true,
        onResult = viewModel::refreshPermissions,
    )
    val localNetworkLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.onLocalNetworkPermissionResult()
    }

    ScreenScaffold(scrollState = listState) {
        val s = state ?: run {
            CenteredProgress()
            return@ScreenScaffold
        }
        val fallbackMin = s.group.fallbackDelay.toMinutes().toInt()

        ScalingLazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            item { ListHeader { Text(stringResource(R.string.settings_title)) } }

            item { ListHeader { Text(stringResource(R.string.settings_section_alerts)) } }
            item {
                FilledTonalButton(
                    onClick = { showThresholdDialog = true },
                    label = { Text(stringResource(R.string.settings_default_threshold)) },
                    secondaryLabel = { Text(stringResource(R.string.battery_percent, s.group.defaultThreshold)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                SwitchButton(
                    checked = s.group.fallbackEnabled,
                    onCheckedChange = { viewModel.setFallback(it, fallbackMin) },
                    label = { Text(stringResource(R.string.settings_fallback)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (s.group.fallbackEnabled) {
                item {
                    FilledTonalButton(
                        onClick = { showFallbackDelayDialog = true },
                        label = { Text(stringResource(R.string.settings_fallback_delay)) },
                        secondaryLabel = { Text(stringResource(R.string.settings_minutes, fallbackMin)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            item { ListHeader { Text(stringResource(R.string.settings_section_background)) } }
            item {
                SwitchButton(
                    checked = s.local.backgroundServiceEnabled,
                    onCheckedChange = viewModel::setBackgroundService,
                    label = { Text(stringResource(R.string.settings_service)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item { ListHeader { Text(stringResource(R.string.settings_section_permissions)) } }
            item {
                FilledTonalButton(
                    onClick = requestNotifications,
                    label = { Text(stringResource(R.string.settings_perm_notifications)) },
                    secondaryLabel = {
                        Text(
                            stringResource(
                                if (s.permissions.notificationsGranted) R.string.settings_perm_granted else R.string.settings_perm_denied,
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                FilledTonalButton(
                    onClick = {
                        if (s.permissions.localNetworkRequired && !s.permissions.localNetworkGranted) {
                            localNetworkLauncher.launch(LocalNetworkPermission.PERMISSION)
                        }
                    },
                    label = { Text(stringResource(R.string.settings_perm_local_network)) },
                    secondaryLabel = {
                        Text(
                            stringResource(
                                when {
                                    !s.permissions.localNetworkRequired -> R.string.settings_perm_not_needed
                                    s.permissions.localNetworkGranted -> R.string.settings_perm_granted
                                    else -> R.string.settings_perm_denied
                                },
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item { ListHeader { Text(stringResource(R.string.settings_section_about)) } }
            item {
                FilledTonalButton(
                    onClick = {},
                    enabled = false,
                    label = { Text(stringResource(R.string.settings_version)) },
                    secondaryLabel = { Text(BuildConfig.VERSION_NAME) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                FilledTonalButton(
                    onClick = onOpenAppLicense,
                    label = { Text(stringResource(R.string.app_license_title)) },
                    secondaryLabel = { Text(stringResource(R.string.app_license_name)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                FilledTonalButton(
                    onClick = onOpenLicenses,
                    label = { Text(stringResource(R.string.licenses_title)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (s.hasPeers) {
                item {
                    Button(
                        onClick = { showLeaveConfirm = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(R.string.settings_forget_all),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }

        AlertDialog(
            visible = showThresholdDialog,
            onDismissRequest = { showThresholdDialog = false },
            title = { Text(stringResource(R.string.settings_default_threshold)) },
        ) {
            items(THRESHOLDS) { value ->
                RadioButton(
                    selected = s.group.defaultThreshold == value,
                    onSelect = {
                        viewModel.setDefaultThreshold(value)
                        showThresholdDialog = false
                    },
                    label = { Text(stringResource(R.string.battery_percent, value)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        AlertDialog(
            visible = showFallbackDelayDialog,
            onDismissRequest = { showFallbackDelayDialog = false },
            title = { Text(stringResource(R.string.settings_fallback_delay)) },
        ) {
            items(FALLBACK_DELAYS) { minutes ->
                RadioButton(
                    selected = fallbackMin == minutes,
                    onSelect = {
                        viewModel.setFallback(s.group.fallbackEnabled, minutes)
                        showFallbackDelayDialog = false
                    },
                    label = { Text(stringResource(R.string.settings_minutes, minutes)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        AlertDialog(
            visible = showLeaveConfirm,
            onDismissRequest = { showLeaveConfirm = false },
            title = { Text(stringResource(R.string.details_leave_title)) },
            confirmButton = {
                Button(onClick = {
                    showLeaveConfirm = false
                    viewModel.leaveGroup()
                }) { Text(stringResource(R.string.action_remove)) }
            },
            dismissButton = {
                FilledTonalButton(onClick = { showLeaveConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}
