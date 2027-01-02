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
package dev.battalert.mrsluffy.feature.devices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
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
import dev.battalert.mrsluffy.domain.repository.PeerCheckResult
import dev.battalert.mrsluffy.feature.activity.WearEventCard
import dev.battalert.mrsluffy.ui.components.CenteredProgress
import dev.battalert.mrsluffy.ui.components.WearEmptyText
import dev.battalert.mrsluffy.ui.components.WearStaticCard
import dev.battalert.mrsluffy.ui.components.chargingLabel
import dev.battalert.mrsluffy.ui.components.connectionColor
import dev.battalert.mrsluffy.ui.components.connectionLabel
import dev.battalert.mrsluffy.ui.components.relativeTime
import dev.battalert.mrsluffy.wearos.R

private val THRESHOLD_OPTIONS: List<Int?> = listOf(null) + Thresholds.allowed

@Composable
fun WearDeviceDetailRoute(deviceId: String, onBack: () -> Unit) {
    val viewModel = hiltViewModel<DeviceDetailViewModel, DeviceDetailViewModel.Factory>(key = deviceId) { it.create(deviceId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val checkState by viewModel.connectionCheck.collectAsStateWithLifecycle()
    WearDeviceDetailScreen(
        state = state,
        checkState = checkState,
        onCheckConnection = viewModel::checkConnection,
        onMakeActive = viewModel::makeActive,
        onUpdateSettings = viewModel::updateSettings,
        onRemove = {
            viewModel.remove()
            onBack()
        },
    )
}

@Composable
private fun WearDeviceDetailScreen(
    state: DeviceDetailUiState,
    checkState: ConnectionCheckState,
    onCheckConnection: () -> Unit,
    onMakeActive: () -> Unit,
    onUpdateSettings: ((dev.battalert.mrsluffy.domain.model.DeviceSettings) -> dev.battalert.mrsluffy.domain.model.DeviceSettings) -> Unit,
    onRemove: () -> Unit,
) {
    val listState = rememberScalingLazyListState()
    var showThresholdDialog by rememberSaveable { mutableStateOf(false) }
    var showRemoveConfirm by rememberSaveable { mutableStateOf(false) }

    ScreenScaffold(scrollState = listState) {
        when (state) {
            DeviceDetailUiState.Loading -> CenteredProgress()

            DeviceDetailUiState.NotFound -> {
                ScalingLazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    item {
                        WearEmptyText(
                            stringResource(R.string.details_not_found),
                            Modifier.padding(16.dp),
                        )
                    }
                }
            }

            is DeviceDetailUiState.Content -> {
                val overview = state.overview
                val device = overview.device
                val battery = device.battery
                val s = device.settings
                val connText = connectionLabel(overview.connection)

                ScalingLazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    item { ListHeader { Text(device.name, maxLines = 2, overflow = TextOverflow.Ellipsis) } }

                    item {
                        WearStaticCard {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    battery?.percentage?.let { stringResource(R.string.battery_percent, it) } ?: "—",
                                    style = MaterialTheme.typography.displayMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(chargingLabel(battery), style = MaterialTheme.typography.bodySmall)
                                if (connText != null) {
                                    Text(
                                        connText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = connectionColor(overview.connection),
                                    )
                                }
                            }
                        }
                    }

                    if (!device.isSelf) {
                        item {
                            FilledTonalButton(
                                onClick = onCheckConnection,
                                enabled = checkState != ConnectionCheckState.Checking,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    when (checkState) {
                                        ConnectionCheckState.Checking -> stringResource(R.string.checking_connection)
                                        is ConnectionCheckState.Done -> checkResultLabel(checkState.result)
                                        ConnectionCheckState.Idle -> stringResource(R.string.check_connection)
                                    },
                                )
                            }
                        }
                    }

                    item {
                        Button(
                            onClick = onMakeActive,
                            enabled = !device.isActive,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                stringResource(
                                    if (device.isActive) R.string.details_is_active else R.string.details_make_active,
                                ),
                            )
                        }
                    }

                    item { ListHeader { Text(stringResource(R.string.details_alerts)) } }

                    item {
                        SwitchButton(
                            checked = s.chargingStartedEnabled,
                            onCheckedChange = { checked -> onUpdateSettings { it.copy(chargingStartedEnabled = checked) } },
                            label = { Text(stringResource(R.string.details_alert_started)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item {
                        SwitchButton(
                            checked = s.thresholdEnabled,
                            onCheckedChange = { checked -> onUpdateSettings { it.copy(thresholdEnabled = checked) } },
                            label = { Text(stringResource(R.string.details_alert_threshold)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item {
                        FilledTonalButton(
                            onClick = { showThresholdDialog = true },
                            label = { Text(stringResource(R.string.details_threshold)) },
                            secondaryLabel = {
                                Text(
                                    s.thresholdPercentage?.let { stringResource(R.string.battery_percent, it) }
                                        ?: stringResource(R.string.details_threshold_default, state.defaultThreshold),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item {
                        SwitchButton(
                            checked = s.chargingStoppedEnabled,
                            onCheckedChange = { checked -> onUpdateSettings { it.copy(chargingStoppedEnabled = checked) } },
                            label = { Text(stringResource(R.string.details_alert_stopped)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item {
                        SwitchButton(
                            checked = s.soundEnabled,
                            onCheckedChange = { checked -> onUpdateSettings { it.copy(soundEnabled = checked) } },
                            label = { Text(stringResource(R.string.details_sound)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item {
                        SwitchButton(
                            checked = s.vibrationEnabled,
                            onCheckedChange = { checked -> onUpdateSettings { it.copy(vibrationEnabled = checked) } },
                            label = { Text(stringResource(R.string.details_vibration)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    item {
                        WearStaticCard {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                InfoLine(stringResource(R.string.details_model), "${device.manufacturer} ${device.model}".trim())
                                InfoLine(stringResource(R.string.details_android), device.androidVersion)
                                device.lastSeenAt?.let { InfoLine(stringResource(R.string.details_last_seen), relativeTime(it, state.nowMs)) }
                                battery?.let {
                                    InfoLine(stringResource(R.string.details_last_battery), relativeTime(it.updatedAt, state.nowMs))
                                }
                            }
                        }
                    }

                    item { ListHeader { Text(stringResource(R.string.details_history)) } }
                    if (state.history.isEmpty()) {
                        item { WearEmptyText(stringResource(R.string.details_no_history)) }
                    } else {
                        items(state.history.take(10), key = { it.event.id }) { eventItem ->
                            WearEventCard(eventItem, state.deviceNames, state.nowMs, showDeviceName = false)
                        }
                    }

                    if (state.hasPeers || !device.isSelf) {
                        item {
                            Button(
                                onClick = { showRemoveConfirm = true },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    stringResource(if (device.isSelf) R.string.details_leave else R.string.details_remove),
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                }

                AlertDialog(
                    visible = showThresholdDialog,
                    onDismissRequest = { showThresholdDialog = false },
                    title = { Text(stringResource(R.string.details_threshold)) },
                ) {
                    items(THRESHOLD_OPTIONS) { opt ->
                        RadioButton(
                            selected = s.thresholdPercentage == opt,
                            onSelect = {
                                onUpdateSettings { it.copy(thresholdPercentage = opt) }
                                showThresholdDialog = false
                            },
                            label = {
                                Text(
                                    opt?.let { stringResource(R.string.battery_percent, it) }
                                        ?: stringResource(R.string.details_threshold_default, state.defaultThreshold),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                AlertDialog(
                    visible = showRemoveConfirm,
                    onDismissRequest = { showRemoveConfirm = false },
                    title = {
                        Text(
                            if (device.isSelf) {
                                stringResource(R.string.details_leave_title)
                            } else {
                                stringResource(R.string.details_remove_title, device.name)
                            },
                        )
                    },
                    confirmButton = {
                        Button(onClick = {
                            showRemoveConfirm = false
                            onRemove()
                        }) { Text(stringResource(R.string.action_remove)) }
                    },
                    dismissButton = {
                        FilledTonalButton(onClick = { showRemoveConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
                    },
                )
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun checkResultLabel(result: PeerCheckResult): String = when (result) {
    PeerCheckResult.REACHABLE -> stringResource(R.string.check_reachable)
    PeerCheckResult.UNREACHABLE -> stringResource(R.string.check_unreachable)
    PeerCheckResult.NO_LOCAL_NETWORK -> stringResource(R.string.check_no_network)
    PeerCheckResult.PERMISSION_REQUIRED -> stringResource(R.string.check_permission)
    PeerCheckResult.NOT_PAIRED -> stringResource(R.string.check_not_paired)
}
