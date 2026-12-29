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
package dev.battalert.mrsluffy.platform.device

import android.content.Context
import android.os.Build
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.battalert.mrsluffy.domain.model.FieldLimits
import javax.inject.Inject

data class HardwareInfo(val manufacturer: String, val model: String, val androidVersion: String, val suggestedName: String)

class DeviceInfoProvider @Inject constructor(@param:ApplicationContext private val context: Context) {
    fun hardware(): HardwareInfo {
        val manufacturer = Build.MANUFACTURER.replaceFirstChar { it.titlecase() }
        val model = Build.MODEL
        val userName = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
        val suggested = userName?.takeIf { it.isNotBlank() }
            ?: if (model.startsWith(manufacturer, ignoreCase = true)) model else "$manufacturer $model"
        return HardwareInfo(manufacturer, model, Build.VERSION.RELEASE, suggested.take(FieldLimits.DEVICE_NAME))
    }
}
