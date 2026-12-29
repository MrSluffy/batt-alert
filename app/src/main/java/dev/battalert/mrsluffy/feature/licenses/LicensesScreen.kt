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
package dev.battalert.mrsluffy.feature.licenses

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.battalert.mrsluffy.R
import dev.battalert.mrsluffy.designsystem.CenteredProgress
import dev.battalert.mrsluffy.designsystem.LargeTitleScaffold
import dev.battalert.mrsluffy.designsystem.groupedListItemColors
import dev.battalert.mrsluffy.designsystem.readableContentWidth
import dev.battalert.mrsluffy.designsystem.rememberUrlOpener
import dev.battalert.mrsluffy.domain.model.OssLibrary

@Composable
fun LicensesRoute(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: LicensesViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LicensesScreen(state = state, onBack = onBack, onSelectFilter = viewModel::selectFilter, modifier = modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(state: LicensesUiState, onBack: () -> Unit, onSelectFilter: (String?) -> Unit, modifier: Modifier = Modifier) {
    var detailsFor by rememberSaveable { mutableStateOf<String?>(null) }

    LargeTitleScaffold(title = stringResource(R.string.licenses_title), onBack = onBack, modifier = modifier) {
        when (state) {
            LicensesUiState.Loading -> CenteredProgress(Modifier.fillMaxSize())

            LicensesUiState.Empty -> Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
                Text(stringResource(R.string.licenses_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            is LicensesUiState.Content -> {
                LazyColumn(
                    Modifier.readableContentWidth(),
                    contentPadding = PaddingValues(bottom = 32.dp),
                ) {
                    item(key = "summary") { SummaryCard(state.totalLibraries) }
                    item(key = "filters") { FilterRow(state, onSelectFilter) }
                    itemsIndexed(state.libraries, key = { _, lib -> lib.coordinates }) { index, lib ->
                        LibraryRow(
                            library = lib,
                            shape = groupShape(index, state.libraries.size),
                            onClick = { detailsFor = lib.coordinates },
                        )
                    }
                }
                state.libraries.firstOrNull { it.coordinates == detailsFor }?.let { lib ->
                    LibraryDetailsSheet(lib, onDismiss = { detailsFor = null })
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(total: Int) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Inventory2, contentDescription = null, modifier = Modifier.size(32.dp))
            Spacer(Modifier.size(16.dp))
            Column {
                Text(
                    pluralStringResource(R.plurals.licenses_summary_title, total, total),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(stringResource(R.string.licenses_summary_text), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun FilterRow(state: LicensesUiState.Content, onSelectFilter: (String?) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "all") {
            LicenseChip(
                label = stringResource(R.string.licenses_filter_all, state.totalLibraries),
                selected = state.selectedFilter == null,
                onClick = { onSelectFilter(null) },
            )
        }
        items(state.filters, key = { it.key }) { filter ->
            LicenseChip(
                label = "${filter.label} · ${filter.count}",
                selected = state.selectedFilter == filter.key,
                onClick = { onSelectFilter(filter.key) },
            )
        }
    }
}

@Composable
private fun LicenseChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        leadingIcon = if (selected) {
            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
    )
}

/** MD3 grouped list: rounded outer corners on the first and last rows, tight inner corners between. */
private fun groupShape(index: Int, size: Int): RoundedCornerShape {
    val outer = 24.dp
    val inner = 4.dp
    return RoundedCornerShape(
        topStart = if (index == 0) outer else inner,
        topEnd = if (index == 0) outer else inner,
        bottomStart = if (index == size - 1) outer else inner,
        bottomEnd = if (index == size - 1) outer else inner,
    )
}

@Composable
private fun LibraryRow(library: OssLibrary, shape: RoundedCornerShape, onClick: () -> Unit) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 1.dp),
    ) {
        ListItem(
            modifier = Modifier.clickable(onClick = onClick),
            colors = groupedListItemColors(),
            leadingContent = { Monogram(library.name) },
            supportingContent = {
                Text(
                    "${library.coordinates} · ${library.version}",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            trailingContent = {
                library.licenses.firstOrNull()?.let { LicenseBadge(it.shortLabel()) }
            },
        ) { Text(library.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun Monogram(name: String) {
    Box(
        Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            (name.firstOrNull { it.isLetterOrDigit() } ?: '?').uppercase(),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

@Composable
private fun LicenseBadge(label: String) {
    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryDetailsSheet(library: OssLibrary, onDismiss: () -> Unit) {
    val open = rememberUrlOpener()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Monogram(library.name)
                Spacer(Modifier.size(16.dp))
                Column {
                    Text(library.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        stringResource(R.string.licenses_version, library.version),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                Text(
                    library.coordinates,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                )
            }
            if (library.artifactCount > 1) {
                Text(
                    pluralStringResource(R.plurals.licenses_artifacts, library.artifactCount, library.artifactCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.licenses_license_header),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            // Each license is one tappable row that opens its text; no duplicate "View license" button.
            library.licenses.forEach { license ->
                val url = license.url
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ListItem(
                        modifier = if (url != null) {
                            Modifier.clickable(onClickLabel = stringResource(R.string.licenses_view_license)) { open(url) }
                        } else {
                            Modifier
                        },
                        colors = groupedListItemColors(),
                        leadingContent = { Icon(Icons.Outlined.Gavel, contentDescription = null) },
                        supportingContent = url?.let { { Text(stringResource(R.string.licenses_view_license)) } },
                        trailingContent = url?.let { { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null) } },
                    ) { Text(license.name) }
                }
            }
            library.projectUrl?.let { url ->
                OutlinedButton(onClick = { open(url) }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Icon(Icons.Outlined.Code, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.licenses_project_page))
                }
            }
        }
    }
}
