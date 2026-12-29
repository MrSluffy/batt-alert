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
package dev.battalert.mrsluffy.domain.model

/** A license as declared by a library. [spdxId] is null for custom terms (e.g. Google SDK terms). */
data class OssLicense(val name: String, val url: String?, val spdxId: String?)

/**
 * One open-source library bundled in the app. Artifacts that share a display name (for example
 * `foo` and `foo-android`) are merged into one entry.
 */
data class OssLibrary(
    val name: String,
    /** groupId:artifactId of the first merged artifact. */
    val coordinates: String,
    val version: String,
    val licenses: List<OssLicense>,
    val projectUrl: String?,
    val artifactCount: Int,
)
