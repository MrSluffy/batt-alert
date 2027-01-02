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
package dev.battalert.mrsluffy.data.licenses

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.battalert.mrsluffy.domain.model.OssLibrary
import dev.battalert.mrsluffy.domain.repository.LicensesRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Reads the Licensee report bundled at build time (app/build.gradle.kts, `licensee { }`). */
@Singleton
class AssetLicensesRepository @Inject constructor(@param:ApplicationContext private val context: Context) : LicensesRepository {
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var cache: List<OssLibrary>? = null

    override suspend fun libraries(): List<OssLibrary> = mutex.withLock {
        cache ?: withContext(Dispatchers.IO) { load() }.also { cache = it }
    }

    private fun load(): List<OssLibrary> {
        val text = try {
            context.assets.open(ASSET_PATH).bufferedReader().use { it.readText() }
        } catch (_: IOException) {
            return emptyList()
        }
        val artifacts = try {
            json.decodeFromString<List<LicenseeArtifact>>(text)
        } catch (_: SerializationException) {
            return emptyList()
        }
        return LicenseeMapper.toLibraries(artifacts)
    }

    private companion object {
        const val ASSET_PATH = "licenses.json"
    }
}
