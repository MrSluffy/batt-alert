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

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.battalert.mrsluffy.BuildConfig
import dev.battalert.mrsluffy.R
import dev.battalert.mrsluffy.data.local.prefs.ThemePreference
import dev.battalert.mrsluffy.designsystem.BatteryColors
import dev.battalert.mrsluffy.designsystem.CenteredProgress
import dev.battalert.mrsluffy.designsystem.GroupDivider
import dev.battalert.mrsluffy.designsystem.GroupedSection
import dev.battalert.mrsluffy.designsystem.LargeTitleScaffold
import dev.battalert.mrsluffy.designsystem.groupedListItemColors
import dev.battalert.mrsluffy.designsystem.readableContentWidth
import dev.battalert.mrsluffy.designsystem.rememberUrlOpener
import dev.battalert.mrsluffy.domain.model.Thresholds
import dev.battalert.mrsluffy.platform.network.LocalNetworkPermission
import dev.battalert.mrsluffy.platform.permission.openAppDetailsSettings
import dev.battalert.mrsluffy.platform.permission.openAppNotificationSettings
import dev.battalert.mrsluffy.platform.permission.openBatteryOptimizationSettings
import dev.battalert.mrsluffy.platform.permission.rememberNotificationPermissionRequest

private val FallbackDelays = listOf(1, 2, 5, 10)

private const val OWNER_GITHUB_URL = "https://github.com/MrSluffy"
private const val OWNER_WEBSITE_URL = "https://mrsluffy.is-pinoy.dev"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenAppLicense: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        viewModel.refreshPermissions()
        onPauseOrDispose { }
    }
    val requestNotifications = rememberNotificationPermissionRequest(
        isPermissionGranted = state?.permissions?.notificationsGranted ?: true,
        onResult = viewModel::refreshPermissions,
    )
    val lanLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.onLocalNetworkPermissionResult() }
    val openLink = rememberUrlOpener()

    LargeTitleScaffold(title = stringResource(R.string.settings_title), onBack = onBack, modifier = modifier) {
        val s = state
        if (s == null) {
            CenteredProgress(Modifier.fillMaxSize())
            return@LargeTitleScaffold
        }
        val delayMinutes = s.group.fallbackDelay.toMinutes().toInt()

        LazyColumn(
            Modifier.readableContentWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "alerts") {
                GroupedSection(stringResource(R.string.settings_section_alerts)) {
                    SettingsRow(
                        icon = Icons.Outlined.BatteryChargingFull,
                        title = stringResource(R.string.settings_default_threshold),
                        summary = stringResource(R.string.settings_default_threshold_desc),
                    )
                    SegmentedChoice(
                        options = Thresholds.allowed,
                        selected = s.group.defaultThreshold,
                        label = { stringResource(R.string.battery_percent, it) },
                        onSelect = viewModel::setDefaultThreshold,
                    )
                    GroupDivider()
                    SwitchSettingsRow(
                        icon = Icons.Outlined.Devices,
                        title = stringResource(R.string.settings_fallback),
                        summary = stringResource(R.string.settings_fallback_desc),
                        checked = s.group.fallbackEnabled,
                        onCheckedChange = { viewModel.setFallback(it, delayMinutes) },
                    )
                    AnimatedVisibility(
                        visible = s.group.fallbackEnabled,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Column {
                            SettingsRow(icon = Icons.Outlined.Timer, title = stringResource(R.string.settings_fallback_delay))
                            SegmentedChoice(
                                options = FallbackDelays,
                                selected = delayMinutes,
                                label = { stringResource(R.string.settings_minutes, it) },
                                onSelect = { viewModel.setFallback(true, it) },
                            )
                        }
                    }
                }
            }

            item(key = "background") {
                GroupedSection(stringResource(R.string.settings_section_background)) {
                    SwitchSettingsRow(
                        icon = Icons.Outlined.Sync,
                        title = stringResource(R.string.settings_service),
                        summary = stringResource(R.string.settings_service_desc),
                        checked = s.local.backgroundServiceEnabled,
                        onCheckedChange = viewModel::setBackgroundService,
                    )
                    GroupDivider()
                    val unrestricted = s.permissions.ignoringBatteryOptimizations
                    SettingsRow(
                        icon = Icons.Outlined.BatterySaver,
                        title = stringResource(R.string.settings_battery_opt),
                        summary = stringResource(
                            if (unrestricted) R.string.settings_battery_opt_ok else R.string.settings_battery_opt_restricted,
                        ),
                        // Opens the system list; BattAlert never requests the exemption programmatically.
                        onClick = { context.openBatteryOptimizationSettings() },
                        trailing = { StatusOrChevron(ok = unrestricted) },
                    )
                }
            }

            item(key = "permissions") {
                GroupedSection(stringResource(R.string.settings_section_permissions)) {
                    PermissionRow(
                        icon = Icons.Outlined.Notifications,
                        label = stringResource(R.string.settings_perm_notifications),
                        required = s.permissions.notificationsRequired,
                        granted = s.permissions.canAlert,
                        onGrant = requestNotifications,
                        onOpen = { context.openAppNotificationSettings() },
                    )
                    GroupDivider()
                    PermissionRow(
                        icon = Icons.Outlined.Wifi,
                        label = stringResource(R.string.settings_perm_local_network),
                        required = s.permissions.localNetworkRequired,
                        granted = s.permissions.localNetworkGranted,
                        onGrant = { lanLauncher.launch(LocalNetworkPermission.PERMISSION) },
                        onOpen = { context.openAppDetailsSettings() },
                    )
                }
            }

            item(key = "appearance") {
                GroupedSection(stringResource(R.string.settings_section_appearance)) {
                    SettingsRow(icon = Icons.Outlined.DarkMode, title = stringResource(R.string.settings_theme))
                    SegmentedChoice(
                        options = ThemePreference.entries,
                        selected = s.local.theme,
                        label = {
                            stringResource(
                                when (it) {
                                    ThemePreference.SYSTEM -> R.string.settings_theme_system
                                    ThemePreference.LIGHT -> R.string.settings_theme_light
                                    ThemePreference.DARK -> R.string.settings_theme_dark
                                },
                            )
                        },
                        onSelect = viewModel::setTheme,
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        GroupDivider()
                        SwitchSettingsRow(
                            icon = Icons.Outlined.Palette,
                            title = stringResource(R.string.settings_dynamic_color),
                            summary = stringResource(R.string.settings_dynamic_color_desc),
                            checked = s.local.dynamicColor,
                            onCheckedChange = viewModel::setDynamicColor,
                        )
                    }
                }
            }

            item(key = "privacy") {
                GroupedSection(stringResource(R.string.settings_section_privacy)) {
                    SettingsRow(
                        icon = Icons.Outlined.Shield,
                        title = stringResource(R.string.settings_privacy_title),
                        summary = stringResource(R.string.settings_privacy_text),
                    )
                    if (s.hasPeers) {
                        GroupDivider()
                        SettingsRow(
                            icon = Icons.AutoMirrored.Outlined.Logout,
                            title = stringResource(R.string.settings_forget_all),
                            onClick = { confirmLeave = true },
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            item(key = "about") {
                GroupedSection(stringResource(R.string.settings_section_about_group)) {
                    SettingsRow(
                        icon = Icons.Outlined.Info,
                        title = stringResource(R.string.settings_section_about),
                        summary = stringResource(R.string.settings_about_text),
                    )
                    GroupDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Tag,
                        title = stringResource(R.string.settings_version),
                        summary = BuildConfig.VERSION_NAME,
                    )
                    GroupDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Gavel,
                        title = stringResource(R.string.app_license_title),
                        summary = stringResource(R.string.app_license_name),
                        onClick = onOpenAppLicense,
                        trailing = { StatusOrChevron(ok = false) },
                    )
                    GroupDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Inventory2,
                        title = stringResource(R.string.licenses_title),
                        summary = stringResource(R.string.licenses_settings_summary),
                        onClick = onOpenLicenses,
                        trailing = { StatusOrChevron(ok = false) },
                    )
                }
            }

            item(key = "owner") {
                OwnerCard(onOpenLink = openLink)
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            icon = { Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null) },
            title = { Text(stringResource(R.string.details_leave_title)) },
            text = { Text(stringResource(R.string.details_leave_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    viewModel.leaveGroup()
                }) { Text(stringResource(R.string.action_remove)) }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/**
 * Product owner credit, laid out like a profile card: avatar with a tonal ring, name, role pill and
 * two equal-width link buttons. The avatar is bundled so it shows offline; links open only on tap.
 */
@Composable
private fun OwnerCard(onOpenLink: (String) -> Unit) {
    GroupedSection(
        title = stringResource(R.string.owner_section),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(R.drawable.img_owner_avatar),
            contentDescription = stringResource(R.string.owner_avatar_cd),
            modifier = Modifier
                .size(96.dp)
                .border(3.dp, MaterialTheme.colorScheme.primary, CircleShape)
                .padding(5.dp)
                .clip(CircleShape),
        )
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.owner_name), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
            Text(
                stringResource(R.string.owner_role),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(onClick = { onOpenLink(OWNER_GITHUB_URL) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Code, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.owner_github), maxLines = 1)
            }
            OutlinedButton(onClick = { onOpenLink(OWNER_WEBSITE_URL) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Language, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.owner_website), maxLines = 1)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.owner_links_caption),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector?,
    title: String,
    summary: String? = null,
    onClick: (() -> Unit)? = null,
    tint: Color = Color.Unspecified,
    trailing: (@Composable () -> Unit)? = null,
) {
    val color = if (tint == Color.Unspecified) MaterialTheme.colorScheme.onSurface else tint
    ListItem(
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
        colors = groupedListItemColors(),
        leadingContent = icon?.let {
            {
                Icon(
                    it,
                    contentDescription = null,
                    tint = if (tint ==
                        Color.Unspecified
                    ) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        tint
                    },
                )
            }
        },
        supportingContent = summary?.let { { Text(it, style = MaterialTheme.typography.bodyMedium) } },
        trailingContent = trailing,
    ) { Text(title, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

/** The whole row toggles the switch (larger touch target, announced as a switch). */
@Composable
private fun SwitchSettingsRow(icon: ImageVector, title: String, summary: String?, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    ListItem(
        modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        colors = groupedListItemColors(),
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        supportingContent = summary?.let { { Text(it, style = MaterialTheme.typography.bodyMedium) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
    ) { Text(title) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> SegmentedChoice(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
        options.forEachIndexed { index, option ->
            // With 5+ narrow segments the checkmark crowds the label; the filled segment already shows selection.
            val showCheck = option == selected && options.size <= 4
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                // Check and label are laid out together so they stay centered inside the segment and the
                // label ellipsizes at large font sizes instead of pushing the check past the border.
                icon = {},
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    if (showCheck) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(SegmentedButtonDefaults.IconSize))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        label(option),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusOrChevron(ok: Boolean) {
    if (ok) {
        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = BatteryColors.Good)
    } else {
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Granted: green check, tap opens system settings. Missing: a tonal "Allow" button with the reason in red. */
@Composable
private fun PermissionRow(icon: ImageVector, label: String, required: Boolean, granted: Boolean, onGrant: () -> Unit, onOpen: () -> Unit) {
    val status = stringResource(
        when {
            !required && granted -> R.string.settings_perm_not_needed
            granted -> R.string.settings_perm_granted
            else -> R.string.settings_perm_denied
        },
    )
    ListItem(
        modifier = Modifier.clickable(onClick = if (granted) onOpen else onGrant),
        colors = groupedListItemColors(),
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        supportingContent = {
            Text(
                status,
                style = MaterialTheme.typography.bodyMedium,
                color = if (granted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
        },
        trailingContent = {
            if (granted) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = BatteryColors.Good)
            } else {
                FilledTonalButton(onClick = onGrant, contentPadding = PaddingValues(horizontal = 16.dp)) {
                    Text(stringResource(R.string.action_grant))
                }
            }
        },
    ) { Text(label) }
}
