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

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dev.battalert.mrsluffy.ui.components.CenteredProgress
import dev.battalert.mrsluffy.ui.components.WearEmptyText
import dev.battalert.mrsluffy.ui.components.WearStaticCard
import dev.battalert.mrsluffy.wearos.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun WearLicensesRoute(viewModel: LicensesViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberScalingLazyListState()

    ScreenScaffold(scrollState = listState) {
        when (val s = state) {
            LicensesUiState.Loading -> CenteredProgress()

            LicensesUiState.Empty -> {
                ScalingLazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    item { ListHeader { Text(stringResource(R.string.licenses_title)) } }
                    item { WearEmptyText(stringResource(R.string.licenses_empty), Modifier.padding(16.dp)) }
                }
            }

            is LicensesUiState.Content -> {
                ScalingLazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    item { ListHeader { Text(stringResource(R.string.licenses_title)) } }
                    item(key = "f_all") {
                        FilledTonalButton(
                            onClick = { viewModel.selectFilter(null) },
                            label = { Text(stringResource(R.string.licenses_filter_all, s.totalLibraries)) },
                            secondaryLabel = if (s.selectedFilter == null) {
                                { Text("Selected") }
                            } else {
                                null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    items(s.filters, key = { "f_" + it.key }) { filter ->
                        val active = s.selectedFilter == filter.key
                        FilledTonalButton(
                            onClick = { viewModel.selectFilter(filter.key) },
                            label = { Text("${filter.label} (${filter.count})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            secondaryLabel = if (active) {
                                { Text("Selected") }
                            } else {
                                null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    items(s.libraries, key = { it.coordinates }) { lib ->
                        WearStaticCard {
                            Column {
                                Text(lib.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val version = stringResource(R.string.licenses_version, lib.version)
                                val license = lib.licenses.firstOrNull()?.shortLabel()
                                val meta = listOfNotNull(version, license).joinToString(" · ")
                                if (meta.isNotEmpty()) {
                                    Text(
                                        meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WearAppLicenseScreen() {
    val context = LocalContext.current
    val text by produceState<List<LicenseText.Paragraph>?>(null) {
        value = withContext(Dispatchers.IO) {
            context.resources
                .openRawResource(dev.battalert.mrsluffy.common.R.raw.license_apache_2_0)
                .bufferedReader()
                .use { it.readText() }
                .let(LicenseText::paragraphs)
        }
    }
    val listState = rememberScalingLazyListState()
    ScreenScaffold(scrollState = listState) {
        ScalingLazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            item { ListHeader { Text(stringResource(R.string.app_license_title)) } }
            item {
                WearStaticCard {
                    Column {
                        Text(stringResource(R.string.app_license_name), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.app_license_copyright),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            val paragraphs = text
            if (paragraphs == null) {
                item { CenteredProgress() }
            } else {
                items(paragraphs) { paragraph ->
                    when (paragraph) {
                        is LicenseText.Paragraph.Title -> Text(
                            paragraph.text,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )

                        is LicenseText.Paragraph.Heading -> Text(
                            paragraph.text,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )

                        is LicenseText.Paragraph.Body -> Text(
                            paragraph.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }
                }
            }
        }
    }
}
