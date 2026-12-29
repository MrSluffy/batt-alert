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

import dev.battalert.mrsluffy.domain.model.OssLibrary
import dev.battalert.mrsluffy.domain.model.OssLicense
import kotlinx.serialization.Serializable

/** Subset of Licensee's artifacts.json format that the app shows. */
@Serializable
data class LicenseeArtifact(
    val groupId: String,
    val artifactId: String,
    val version: String,
    val name: String? = null,
    val spdxLicenses: List<SpdxLicense> = emptyList(),
    val unknownLicenses: List<UnknownLicense> = emptyList(),
    val scm: Scm? = null,
)

@Serializable
data class SpdxLicense(val identifier: String, val name: String, val url: String? = null)

@Serializable
data class UnknownLicense(val name: String? = null, val url: String? = null)

@Serializable
data class Scm(val url: String? = null)

object LicenseeMapper {
    /** Merges artifacts that share a display name and sorts libraries case-insensitively. */
    fun toLibraries(artifacts: List<LicenseeArtifact>): List<OssLibrary> = artifacts
        .groupBy { displayName(it) }
        .map { (name, group) ->
            val first = group.first()
            OssLibrary(
                name = name,
                coordinates = "${first.groupId}:${first.artifactId}",
                version = first.version,
                licenses = group.flatMap(::licensesOf).distinctBy { it.spdxId ?: it.url ?: it.name },
                projectUrl = group.firstNotNullOfOrNull { it.scm?.url }?.takeIf(::isWebUrl),
                artifactCount = group.size,
            )
        }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    private fun displayName(artifact: LicenseeArtifact): String = artifact.name?.takeIf { it.isNotBlank() && it != artifact.artifactId }
        ?: artifact.artifactId.removeSuffix("-android").removeSuffix("-jvm")

    private fun licensesOf(artifact: LicenseeArtifact): List<OssLicense> =
        artifact.spdxLicenses.map { OssLicense(it.name, it.url?.takeIf(::isWebUrl), it.identifier) } +
            artifact.unknownLicenses.map { OssLicense(it.name ?: it.url ?: "Unknown license", it.url?.takeIf(::isWebUrl), null) }

    /** Only http(s) links are opened from the UI. */
    private fun isWebUrl(url: String): Boolean = url.startsWith("https://") || url.startsWith("http://")
}
