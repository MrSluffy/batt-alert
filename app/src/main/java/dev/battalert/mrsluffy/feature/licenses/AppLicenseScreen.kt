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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.battalert.mrsluffy.R
import dev.battalert.mrsluffy.designsystem.CenteredProgress
import dev.battalert.mrsluffy.designsystem.LargeTitleScaffold
import dev.battalert.mrsluffy.designsystem.readableContentWidth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** BattAlert's own license: copyright notice plus the full Apache License 2.0 text (bundled, offline). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppLicenseScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val resources = LocalResources.current
    val text by produceState<String?>(null) {
        value = withContext(Dispatchers.IO) {
            resources.openRawResource(dev.battalert.mrsluffy.common.R.raw.license_apache_2_0).bufferedReader().use { it.readText() }
        }
    }
    LargeTitleScaffold(title = stringResource(R.string.app_license_title), onBack = onBack, modifier = modifier) {
        LazyColumn(
            Modifier.readableContentWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "notice") {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Gavel, contentDescription = null, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.size(16.dp))
                        Column {
                            Text(stringResource(R.string.app_license_name), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.app_license_copyright), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            item(key = "text") {
                val body = text
                if (body == null) {
                    CenteredProgress(Modifier.fillMaxWidth().padding(32.dp))
                } else {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SelectionContainer {
                            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                LicenseText.paragraphs(body).forEach { paragraph ->
                                    when (paragraph) {
                                        is LicenseText.Paragraph.Title -> Text(
                                            paragraph.text,
                                            style = MaterialTheme.typography.titleSmall,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth(),
                                        )

                                        is LicenseText.Paragraph.Heading -> Text(
                                            paragraph.text,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(top = 8.dp),
                                        )

                                        is LicenseText.Paragraph.Body -> Text(
                                            paragraph.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
}
