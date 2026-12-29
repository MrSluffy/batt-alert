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
package dev.battalert.mrsluffy.platform.network

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Android 17 (API 37) Local Network Protections: apps targeting 37+ need the runtime permission
 * ACCESS_LOCAL_NETWORK (NEARBY_DEVICES group) for any LAN traffic, including NsdManager and
 * *incoming* TCP. BattAlert must accept inbound connections, which the NSD picker cannot cover,
 * so the broad permission is required. On older platforms LAN access is implied by INTERNET.
 */
class LocalNetworkPermission @Inject constructor(@param:ApplicationContext private val context: Context) {
    val isRequired: Boolean get() = Build.VERSION.SDK_INT >= API_37

    fun isGranted(): Boolean = !isRequired || ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

    companion object {
        const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
        private const val API_37 = 37
    }
}
