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

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowSizeClass
import dev.battalert.mrsluffy.R
import dev.battalert.mrsluffy.designsystem.BattAlertTheme
import dev.battalert.mrsluffy.designsystem.BatteryGauge
import dev.battalert.mrsluffy.designsystem.CenteredProgress
import dev.battalert.mrsluffy.designsystem.ConnectionPill
import dev.battalert.mrsluffy.designsystem.SectionHeader
import dev.battalert.mrsluffy.designsystem.StatusPill
import dev.battalert.mrsluffy.designsystem.relativeTime
import dev.battalert.mrsluffy.domain.model.ChargingSource
import dev.battalert.mrsluffy.domain.model.ChargingStatus
import dev.battalert.mrsluffy.domain.model.ConnectionState
import dev.battalert.mrsluffy.domain.model.Device
import dev.battalert.mrsluffy.domain.model.DeviceBattery
import dev.battalert.mrsluffy.domain.model.DeviceSettings
import dev.battalert.mrsluffy.domain.usecase.DeviceOverview
import dev.battalert.mrsluffy.feature.activity.EventRow
import dev.battalert.mrsluffy.platform.network.LocalNetworkPermission
import dev.battalert.mrsluffy.platform.permission.openAppNotificationSettings
import dev.battalert.mrsluffy.platform.permission.rememberNotificationPermissionRequest
import java.time.Instant

data class DashboardActions(
    val openSettings: () -> Unit = {},
    val openDevice: (String) -> Unit = {},
    val openPairing: () -> Unit = {},
    val openActivity: () -> Unit = {},
    val setActive: (String) -> Unit = {},
    val enableService: () -> Unit = {},
    val requestNotifications: () -> Unit = {},
    val requestLocalNetwork: () -> Unit = {},
    val openNotificationSettings: () -> Unit = {},
    val refresh: () -> Unit = {},
)

@Composable
fun DashboardRoute(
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
    DashboardScreen(
        state = state,
        refreshing = refreshing,
        actions = DashboardActions(
            refresh = viewModel::refresh,
            openSettings = onOpenSettings,
            openDevice = onOpenDevice,
            openPairing = onOpenPairing,
            openActivity = onOpenActivity,
            setActive = viewModel::setActiveDevice,
            enableService = viewModel::enableBackgroundService,
            requestNotifications = requestNotifications,
            requestLocalNetwork = { localNetworkLauncher.launch(LocalNetworkPermission.PERMISSION) },
            openNotificationSettings = { context.openAppNotificationSettings() },
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(state: DashboardUiState, actions: DashboardActions, modifier: Modifier = Modifier, refreshing: Boolean = false) {
    var showActiveSheet by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    // MD3: the extended FAB collapses to an icon once the user scrolls into the list.
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    Scaffold(
        modifier = modifier,
        floatingActionButton = {
            if (state is DashboardUiState.Content) {
                ExtendedFloatingActionButton(
                    onClick = actions.openPairing,
                    expanded = fabExpanded,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.quick_add_device)) },
                )
            }
        },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.dashboard_title), fontWeight = FontWeight.SemiBold)
                        val active = (state as? DashboardUiState.Content)?.activeDevice
                        if (active != null) {
                            Text(
                                stringResource(R.string.dashboard_alerts_go_to) + " " + active.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = {
                    if ((state as? DashboardUiState.Content)?.hasPeers == true) {
                        IconButton(onClick = actions.refresh, enabled = !refreshing) {
                            Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.refresh_cd))
                        }
                    }
                    IconButton(onClick = actions.openSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.action_settings))
                    }
                },
            )
        },
    ) { padding ->
        when (state) {
            DashboardUiState.Loading -> CenteredProgress(Modifier.fillMaxSize().padding(padding))

            is DashboardUiState.Content -> PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = actions.refresh,
                modifier = Modifier.fillMaxSize().padding(padding),
            ) {
                val wide = currentWindowAdaptiveInfoV2().windowSizeClass
                    .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
                if (wide) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(bottom = FAB_CLEARANCE)) {
                            devicesSection(state, actions) { showActiveSheet = true }
                        }
                        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = FAB_CLEARANCE)) {
                            activitySection(state, actions)
                        }
                    }
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        state = listState,
                        // Extra bottom space so the FAB never covers the last activity row.
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = FAB_CLEARANCE),
                    ) {
                        devicesSection(state, actions) { showActiveSheet = true }
                        activitySection(state, actions)
                    }
                }
                if (showActiveSheet) {
                    ActiveDeviceSheet(
                        devices = state.devices.map { it.device },
                        onSelect = {
                            actions.setActive(it)
                            showActiveSheet = false
                        },
                        onDismiss = { showActiveSheet = false },
                    )
                }
            }
        }
    }
}

private fun LazyListScope.devicesSection(state: DashboardUiState.Content, actions: DashboardActions, onSwitchActive: () -> Unit) {
    if (!state.setup.complete) item(key = "setup") { SetupCard(state.setup, actions) }
    state.activeDevice?.let { active ->
        val selfId = state.devices.firstOrNull { it.device.isSelf }?.device?.id
        item(key = "active") {
            ActiveDeviceCard(
                active = active,
                canChange = state.hasPeers,
                onChange = onSwitchActive,
                onUseThisPhone = { selfId?.let(actions.setActive) },
            )
        }
    }
    item(key = "phones_header") { SectionHeader(stringResource(R.string.dashboard_your_phones)) }
    items(state.devices, key = { it.device.id }) { overview ->
        DeviceCard(overview, state.nowMs, onClick = { actions.openDevice(overview.device.id) })
        Spacer(Modifier.height(10.dp))
    }
    if (!state.hasPeers) item(key = "pair_cta") { PairCallToAction() }
}

private fun LazyListScope.activitySection(state: DashboardUiState.Content, actions: DashboardActions) {
    item(key = "activity_header") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionHeader(stringResource(R.string.dashboard_recent_activity), Modifier.weight(1f))
            if (state.recent.isNotEmpty()) TextButton(onClick = actions.openActivity) { Text(stringResource(R.string.dashboard_see_all)) }
        }
    }
    if (state.pendingDeliveries > 0) {
        item(key = "pending") {
            Text(
                stringResource(R.string.pending_deliveries, state.pendingDeliveries),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
    if (state.recent.isEmpty()) {
        item(key = "no_activity") {
            Text(stringResource(R.string.dashboard_no_activity), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        items(state.recent, key = { "e_" + it.event.id }) { EventRow(it, state.deviceNames, state.nowMs) }
    }
}

@Composable
private fun SetupCard(setup: SetupState, actions: DashboardActions) {
    Card(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.WarningAmber, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.titleMedium)
            }
            if (setup.needsNotificationPermission) {
                SetupItem(stringResource(R.string.setup_notifications), stringResource(R.string.action_grant), actions.requestNotifications)
            }
            if (setup.alertChannelsBlocked) {
                SetupItem(
                    stringResource(R.string.setup_channels_blocked),
                    stringResource(R.string.action_open_settings),
                    actions.openNotificationSettings,
                )
            }
            if (setup.needsLocalNetworkPermission) {
                SetupItem(stringResource(R.string.setup_local_network), stringResource(R.string.action_grant), actions.requestLocalNetwork)
            }
            if (setup.backgroundServiceDisabled) {
                SetupItem(stringResource(R.string.setup_service), stringResource(R.string.action_turn_on), actions.enableService)
            }
        }
    }
}

@Composable
private fun SetupItem(text: String, action: String, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onClick) { Text(action) }
    }
}

/**
 * Where routine alerts go. The phone you are holding is the most likely new on-hand phone, so
 * when it is not the current one, "Use this phone" is the primary (filled) action and "Change"
 * (pick any phone) is secondary, following MD3 emphasis rules for card actions.
 */
@Composable
private fun ActiveDeviceCard(active: Device, canChange: Boolean, onChange: () -> Unit, onUseThisPhone: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.PhoneAndroid, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.dashboard_alerts_go_to), style = MaterialTheme.typography.labelMedium)
                    Text(active.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (active.isSelf) {
                        Text(
                            stringResource(R.string.this_device),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        )
                    }
                }
            }
            if (canChange) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (active.isSelf) {
                        FilledTonalButton(onClick = onChange) { Text(stringResource(R.string.dashboard_change_active)) }
                    } else {
                        TextButton(onClick = onChange) { Text(stringResource(R.string.dashboard_change_active)) }
                        Button(onClick = onUseThisPhone) {
                            Icon(Icons.Filled.PhoneAndroid, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                            Text(stringResource(R.string.action_use_this_phone))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DeviceCard(overview: DeviceOverview, nowMs: Long, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val device = overview.device
    val battery = device.battery
    ElevatedCard(onClick = onClick, modifier = modifier.fillMaxWidth().widthIn(max = 640.dp)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        device.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (device.isActive) StatusPill(stringResource(R.string.badge_active), MaterialTheme.colorScheme.primary)
                }
                Text(
                    chargingLabel(battery),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (battery?.pluggedIn ==
                        true
                    ) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ConnectionPill(overview.connection)
                    if (!device.isSelf && battery != null) {
                        Text(
                            if (overview.batteryStale) {
                                stringResource(R.string.stale_suffix, relativeTime(battery.updatedAt, nowMs))
                            } else {
                                stringResource(R.string.updated_suffix, relativeTime(battery.updatedAt, nowMs))
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    battery?.percentage?.let { stringResource(R.string.battery_percent, it) } ?: "—",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (overview.batteryStale) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
                BatteryGauge(battery?.percentage, charging = battery?.pluggedIn == true, stale = overview.batteryStale)
            }
        }
    }
}

@Composable
fun chargingLabel(battery: DeviceBattery?): String = when {
    battery == null -> stringResource(R.string.battery_unknown)
    battery.pluggedIn && battery.status == ChargingStatus.NOT_CHARGING -> stringResource(R.string.plugged_not_charging)
    battery.pluggedIn -> stringResource(R.string.charging)
    else -> stringResource(R.string.not_charging)
}

/** Empty-state explanation; the "Add phone" FAB is the single entry point to pairing. */
@Composable
private fun PairCallToAction() {
    Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.dashboard_pair_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.dashboard_pair_text), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private val FAB_CLEARANCE = 96.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveDeviceSheet(devices: List<Device>, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text(stringResource(R.string.active_sheet_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.active_sheet_text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            devices.forEach { d ->
                Row(
                    Modifier.fillMaxWidth()
                        .selectable(selected = d.isActive, onClick = { onSelect(d.id) }, role = Role.RadioButton)
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = d.isActive, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        d.name + if (d.isSelf) " · " + stringResource(R.string.this_device) else "",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun DashboardPreview() {
    val now = Instant.ofEpochSecond(1_800_000_000)
    fun device(id: String, name: String, pct: Int, plugged: Boolean, self: Boolean, active: Boolean) = Device(
        id, name, "Google", "Pixel", "17", self,
        DeviceBattery(
            pct,
            if (plugged) ChargingStatus.CHARGING else ChargingStatus.DISCHARGING,
            if (plugged) ChargingSource.AC else ChargingSource.NONE,
            plugged,
            now,
        ),
        now, active, DeviceSettings(id),
    )
    BattAlertTheme(dynamicColor = false) {
        DashboardScreen(
            state = DashboardUiState.Content(
                devices = listOf(
                    DeviceOverview(device("b", "Phone B", 65, false, true, true), null, false),
                    DeviceOverview(device("a", "Phone A", 85, true, false, false), ConnectionState.CONNECTED, false),
                    DeviceOverview(device("c", "Phone C", 30, false, false, false), ConnectionState.DISCONNECTED, true),
                ),
                activeDevice = device("b", "Phone B", 65, false, true, true),
                recent = emptyList(),
                deviceNames = mapOf(),
                pendingDeliveries = 0,
                setup = SetupState(),
                nowMs = now.toEpochMilli(),
            ),
            actions = DashboardActions(),
        )
    }
}
