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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.battalert.mrsluffy.R
import dev.battalert.mrsluffy.designsystem.BackButton
import dev.battalert.mrsluffy.designsystem.BatteryGauge
import dev.battalert.mrsluffy.designsystem.CenteredProgress
import dev.battalert.mrsluffy.designsystem.ConnectionPill
import dev.battalert.mrsluffy.designsystem.SectionHeader
import dev.battalert.mrsluffy.designsystem.relativeTime
import dev.battalert.mrsluffy.domain.model.DeviceSettings
import dev.battalert.mrsluffy.domain.model.FieldLimits
import dev.battalert.mrsluffy.domain.model.Thresholds
import dev.battalert.mrsluffy.domain.repository.PeerCheckResult
import dev.battalert.mrsluffy.feature.activity.EventRow
import dev.battalert.mrsluffy.feature.dashboard.chargingLabel

@Composable
fun DeviceDetailRoute(deviceId: String, onBack: () -> Unit) {
    val viewModel = hiltViewModel<DeviceDetailViewModel, DeviceDetailViewModel.Factory>(
        key = deviceId,
        creationCallback = { it.create(deviceId) },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val check by viewModel.connectionCheck.collectAsStateWithLifecycle()
    DeviceDetailScreen(
        state = state,
        connectionCheck = check,
        onCheckConnection = viewModel::checkConnection,
        onBack = onBack,
        onRename = viewModel::rename,
        onMakeActive = viewModel::makeActive,
        onSettings = viewModel::updateSettings,
        onRemove = viewModel::remove,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DeviceDetailScreen(
    state: DeviceDetailUiState,
    connectionCheck: ConnectionCheckState,
    onCheckConnection: () -> Unit,
    onBack: () -> Unit,
    onRename: (String) -> Unit,
    onMakeActive: () -> Unit,
    onSettings: ((DeviceSettings) -> DeviceSettings) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showRename by rememberSaveable { mutableStateOf(false) }
    var showRemove by rememberSaveable { mutableStateOf(false) }
    val content = state as? DeviceDetailUiState.Content
    // Used inside a one-shot effect below; always invoke the latest lambda.
    val currentOnBack by rememberUpdatedState(onBack)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(content?.overview?.device?.name.orEmpty()) },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    if (content != null) {
                        IconButton(onClick = { showRename = true }) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.details_rename))
                        }
                    }
                },
            )
        },
    ) { padding ->
        when (state) {
            DeviceDetailUiState.Loading -> CenteredProgress(Modifier.fillMaxSize().padding(padding))

            DeviceDetailUiState.NotFound -> {
                LaunchedEffect(Unit) { currentOnBack() }
                Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { Text(stringResource(R.string.details_not_found)) }
            }

            is DeviceDetailUiState.Content -> {
                val device = state.overview.device
                val battery = device.battery
                val settings = device.settings
                LazyColumn(
                    Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
                ) {
                    item {
                        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    battery?.percentage?.let { stringResource(R.string.battery_percent, it) } ?: "—",
                                    style = MaterialTheme.typography.displayMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    chargingLabel(battery),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                ConnectionPill(state.overview.connection)
                                if (!device.isSelf) ConnectionCheck(device.name, connectionCheck, onCheckConnection)
                            }
                            BatteryGauge(battery?.percentage, battery?.pluggedIn == true, state.overview.batteryStale, width = 96.dp)
                        }
                    }
                    item {
                        if (device.isActive) {
                            ListItem(
                                leadingContent = { Icon(Icons.Filled.PhoneAndroid, contentDescription = null) },
                            ) { Text(stringResource(R.string.details_is_active)) }
                        } else {
                            Button(onClick = onMakeActive, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.details_make_active))
                            }
                        }
                    }
                    item {
                        InfoRow(stringResource(R.string.details_model), "${device.manufacturer} ${device.model}")
                        InfoRow(stringResource(R.string.details_android), device.androidVersion)
                        if (!device.isSelf) {
                            InfoRow(stringResource(R.string.details_last_seen), relativeTime(device.lastSeenAt, state.nowMs))
                            InfoRow(stringResource(R.string.details_last_battery), relativeTime(battery?.updatedAt, state.nowMs))
                        }
                    }
                    item { SectionHeader(stringResource(R.string.details_alerts)) }
                    item {
                        ToggleRow(stringResource(R.string.details_alert_started), settings.chargingStartedEnabled) { v ->
                            onSettings { it.copy(chargingStartedEnabled = v) }
                        }
                        ToggleRow(stringResource(R.string.details_alert_threshold), settings.thresholdEnabled) { v ->
                            onSettings { it.copy(thresholdEnabled = v) }
                        }
                        if (settings.thresholdEnabled) {
                            Text(
                                stringResource(R.string.details_threshold),
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = settings.thresholdPercentage == null,
                                    onClick = { onSettings { it.copy(thresholdPercentage = null) } },
                                    label = { Text(stringResource(R.string.details_threshold_default, state.defaultThreshold)) },
                                )
                                Thresholds.allowed.forEach { t ->
                                    FilterChip(
                                        selected = settings.thresholdPercentage == t,
                                        onClick = { onSettings { it.copy(thresholdPercentage = t) } },
                                        label = { Text(stringResource(R.string.battery_percent, t)) },
                                    )
                                }
                            }
                        }
                        ToggleRow(stringResource(R.string.details_alert_stopped), settings.chargingStoppedEnabled) { v ->
                            onSettings { it.copy(chargingStoppedEnabled = v) }
                        }
                        ToggleRow(stringResource(R.string.details_sound), settings.soundEnabled) { v ->
                            onSettings { it.copy(soundEnabled = v) }
                        }
                        ToggleRow(stringResource(R.string.details_vibration), settings.vibrationEnabled) { v ->
                            onSettings { it.copy(vibrationEnabled = v) }
                        }
                    }
                    item { SectionHeader(stringResource(R.string.details_history)) }
                    if (state.history.isEmpty()) {
                        item { Text(stringResource(R.string.details_no_history), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    } else {
                        items(state.history, key = { it.event.id }) {
                            EventRow(it, state.deviceNames, state.nowMs, showDeviceName = false)
                            HorizontalDivider()
                        }
                    }
                    if (!device.isSelf || state.hasPeers) {
                        item {
                            Spacer(Modifier.height(24.dp))
                            OutlinedButton(
                                onClick = { showRemove = true },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            ) {
                                Text(stringResource(if (device.isSelf) R.string.details_leave else R.string.details_remove))
                            }
                        }
                    }
                }

                if (showRename) {
                    RenameDialog(device.name, onDismiss = { showRename = false }, onConfirm = {
                        onRename(it)
                        showRename = false
                    })
                }
                if (showRemove) {
                    AlertDialog(
                        onDismissRequest = { showRemove = false },
                        title = {
                            Text(
                                if (device.isSelf) {
                                    stringResource(
                                        R.string.details_leave_title,
                                    )
                                } else {
                                    stringResource(R.string.details_remove_title, device.name)
                                },
                            )
                        },
                        text = { Text(stringResource(if (device.isSelf) R.string.details_leave_text else R.string.details_remove_text)) },
                        confirmButton = {
                            TextButton(onClick = {
                                showRemove = false
                                onRemove()
                                if (!device.isSelf) onBack()
                            }) {
                                Text(stringResource(R.string.action_remove))
                            }
                        },
                        dismissButton = { TextButton(onClick = { showRemove = false }) { Text(stringResource(R.string.action_cancel)) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectionCheck(name: String, state: ConnectionCheckState, onCheck: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = onCheck, enabled = state != ConnectionCheckState.Checking, contentPadding = PaddingValues(0.dp)) {
            if (state == ConnectionCheckState.Checking) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.checking_connection))
            } else {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.check_connection))
            }
        }
        if (state is ConnectionCheckState.Done) {
            val ok = state.result == PeerCheckResult.REACHABLE
            Text(
                when (state.result) {
                    PeerCheckResult.REACHABLE -> stringResource(R.string.check_reachable)
                    PeerCheckResult.UNREACHABLE -> stringResource(R.string.check_unreachable, name)
                    PeerCheckResult.NO_LOCAL_NETWORK -> stringResource(R.string.check_no_network)
                    PeerCheckResult.PERMISSION_REQUIRED -> stringResource(R.string.check_permission)
                    PeerCheckResult.NOT_PAIRED -> stringResource(R.string.check_not_paired)
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
        modifier = Modifier.widthIn(max = 640.dp),
    ) { Text(label) }
}

@Composable
private fun RenameDialog(current: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    val valid = name.isNotBlank() && name.length <= FieldLimits.DEVICE_NAME
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.details_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(FieldLimits.DEVICE_NAME) },
                label = { Text(stringResource(R.string.details_name_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onConfirm(name.trim()) }) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
