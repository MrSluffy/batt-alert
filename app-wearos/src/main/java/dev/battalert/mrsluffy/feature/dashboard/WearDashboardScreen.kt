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
package dev.battalert.mrsluffy.feature.dashboard

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dev.battalert.mrsluffy.domain.model.Device
import dev.battalert.mrsluffy.domain.usecase.DeviceOverview
import dev.battalert.mrsluffy.feature.activity.WearEventCard
import dev.battalert.mrsluffy.platform.network.LocalNetworkPermission
import dev.battalert.mrsluffy.ui.components.CenteredProgress
import dev.battalert.mrsluffy.ui.components.WearEmptyText
import dev.battalert.mrsluffy.ui.components.chargingLabel
import dev.battalert.mrsluffy.ui.components.connectionColor
import dev.battalert.mrsluffy.ui.components.connectionLabel
import dev.battalert.mrsluffy.ui.components.openAppNotificationSettings
import dev.battalert.mrsluffy.ui.components.relativeTime
import dev.battalert.mrsluffy.ui.components.rememberNotificationPermissionRequest
import dev.battalert.mrsluffy.wearos.R

@Composable
fun WearDashboardRoute(
    onOpenSettings: () -> Unit,
    onOpenDevice: (String) -> Unit,
    onOpenPairing: () -> Unit,
    onOpenActivity: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val refreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        viewModel.onResume()
        onPauseOrDispose { }
    }
    val requestNotifications = rememberNotificationPermissionRequest(
        isPermissionGranted = (state as? DashboardUiState.Content)?.setup?.needsNotificationPermission != true,
        onResult = viewModel::refreshPermissions,
    )
    val localNetworkLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.onLocalNetworkPermissionResult()
    }
    WearDashboardScreen(
        state = state,
        refreshing = refreshing,
        onOpenSettings = onOpenSettings,
        onOpenDevice = onOpenDevice,
        onOpenPairing = onOpenPairing,
        onOpenActivity = onOpenActivity,
        onSetActive = viewModel::setActiveDevice,
        onEnableService = viewModel::enableBackgroundService,
        onRequestNotifications = requestNotifications,
        onRequestLocalNetwork = { localNetworkLauncher.launch(LocalNetworkPermission.PERMISSION) },
        onOpenNotificationSettings = { context.openAppNotificationSettings() },
        onRefresh = viewModel::refresh,
    )
}

@Composable
private fun WearDashboardScreen(
    state: DashboardUiState,
    refreshing: Boolean,
    onOpenSettings: () -> Unit,
    onOpenDevice: (String) -> Unit,
    onOpenPairing: () -> Unit,
    onOpenActivity: () -> Unit,
    onSetActive: (String) -> Unit,
    onEnableService: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestLocalNetwork: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onRefresh: () -> Unit,
) {
    var showActivePicker by rememberSaveable { mutableStateOf(false) }
    val listState = rememberScalingLazyListState()

    ScreenScaffold(scrollState = listState) {
        when (state) {
            DashboardUiState.Loading -> CenteredProgress()

            is DashboardUiState.Content -> {
                ScalingLazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    item { ListHeader { Text(stringResource(R.string.dashboard_title)) } }

                    if (!state.setup.complete) {
                        item(key = "setup_header") {
                            ListHeader {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.Filled.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(stringResource(R.string.setup_title))
                                }
                            }
                        }
                        if (state.setup.needsNotificationPermission) {
                            item(key = "setup_notif") {
                                Button(onClick = onRequestNotifications, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.setup_notifications))
                                }
                            }
                        }
                        if (state.setup.alertChannelsBlocked) {
                            item(key = "setup_channels") {
                                Button(onClick = onOpenNotificationSettings, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.setup_channels_blocked))
                                }
                            }
                        }
                        if (state.setup.needsLocalNetworkPermission) {
                            item(key = "setup_local_net") {
                                Button(onClick = onRequestLocalNetwork, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.setup_local_network))
                                }
                            }
                        }
                        if (state.setup.backgroundServiceDisabled) {
                            item(key = "setup_service") {
                                Button(onClick = onEnableService, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.setup_service))
                                }
                            }
                        }
                    }

                    state.activeDevice?.let { active ->
                        item(key = "active") {
                            WearActiveDeviceCard(
                                active = active,
                                canChange = state.hasPeers,
                                onClick = { if (state.hasPeers) showActivePicker = true },
                            )
                        }
                    }

                    item(key = "devices_header") { ListHeader { Text(stringResource(R.string.dashboard_your_devices)) } }

                    items(state.devices, key = { it.device.id }) { overview ->
                        WearDeviceCard(overview, state.nowMs, onClick = { onOpenDevice(overview.device.id) })
                    }

                    if (!state.hasPeers) {
                        item(key = "pair_hint") {
                            WearEmptyText(
                                stringResource(R.string.dashboard_pair_hint),
                                Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }
                    }

                    item(key = "activity_header") { ListHeader { Text(stringResource(R.string.dashboard_recent_activity)) } }

                    if (state.pendingDeliveries > 0) {
                        item(key = "pending") {
                            Text(
                                stringResource(R.string.pending_deliveries, state.pendingDeliveries),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }

                    if (state.recent.isEmpty()) {
                        item(key = "no_activity") {
                            WearEmptyText(stringResource(R.string.dashboard_no_activity))
                        }
                    } else {
                        items(state.recent.take(3), key = { "e_" + it.event.id }) { eventItem ->
                            WearEventCard(eventItem, state.deviceNames, state.nowMs)
                        }
                        item(key = "see_all") {
                            FilledTonalButton(onClick = onOpenActivity, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.dashboard_see_all))
                            }
                        }
                    }

                    item(key = "actions_pair") {
                        Button(
                            onClick = onOpenPairing,
                            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                            label = { Text(stringResource(R.string.quick_add_device)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (state.hasPeers) {
                        item(key = "actions_refresh") {
                            FilledTonalButton(
                                onClick = onRefresh,
                                enabled = !refreshing,
                                icon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                                label = { Text(stringResource(R.string.refresh_label)) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    item(key = "actions_settings") {
                        FilledTonalButton(
                            onClick = onOpenSettings,
                            icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                            label = { Text(stringResource(R.string.action_settings)) },
                            colors = ButtonDefaults.filledTonalButtonColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                ActiveDevicePickerDialog(
                    visible = showActivePicker,
                    devices = state.devices.map { it.device },
                    onSelect = {
                        onSetActive(it)
                        showActivePicker = false
                    },
                    onDismiss = { showActivePicker = false },
                )
            }
        }
    }
}

@Composable
private fun WearActiveDeviceCard(active: Device, canChange: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        enabled = canChange,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Text(
                stringResource(R.string.dashboard_alerts_go_to),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                active.name + if (active.isSelf) " · " + stringResource(R.string.this_device) else "",
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (canChange) {
                Text(
                    stringResource(R.string.dashboard_change_active),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun WearDeviceCard(overview: DeviceOverview, nowMs: Long, onClick: () -> Unit) {
    val device = overview.device
    val battery = device.battery
    val connLabel = connectionLabel(overview.connection)
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    device.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    chargingLabel(battery),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (battery?.pluggedIn == true) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                )
                if (connLabel != null) {
                    val timeSuffix = if (!device.isSelf && battery != null) {
                        " · " + relativeTime(battery.updatedAt, nowMs)
                    } else {
                        ""
                    }
                    Text(
                        connLabel + timeSuffix,
                        style = MaterialTheme.typography.labelSmall,
                        color = connectionColor(overview.connection),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                battery?.percentage?.let { stringResource(R.string.battery_percent, it) } ?: "—",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (overview.batteryStale) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun ActiveDevicePickerDialog(
    visible: Boolean,
    devices: List<Device>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.active_sheet_title)) },
    ) {
        items(devices, key = { it.id }) { d ->
            RadioButton(
                selected = d.isActive,
                onSelect = { onSelect(d.id) },
                label = {
                    Text(
                        d.name + if (d.isSelf) " · " + stringResource(R.string.this_device) else "",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
