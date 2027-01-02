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
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.licensee) apply false
    alias(libs.plugins.spotless)
    alias(libs.plugins.android.library) apply false
}

// ./gradlew spotlessCheck (verify) / spotlessApply (fix). Base ktlint style lives in .editorconfig.
// Every source file must start with the Apache 2.0 notice in spotless/copyright.txt; spotlessApply adds it
// ($YEAR becomes the current year on files that do not have a header yet; existing years are kept).
val licenseHeader = rootProject.file("spotless/copyright.txt")

spotless {
    java {
        // The root project has no Java plugin, so targets are explicit.
        target("**/*.java")
        targetExclude("**/build/**")
        googleJavaFormat().aosp()
        removeUnusedImports()
        licenseHeaderFile(licenseHeader)
    }
    kotlin {
        target("**/*.kt")
        targetExclude("**/build/**")
        ktlint(libs.ktlint.get().version).customRuleSets(
            listOf(libs.composeRules.get().toString()),
        ).editorConfigOverride(
            mapOf(
                "ktlint_compose_compositionlocal-allowlist" to "disabled",
                "ktlint_compose_lambda-param-event-trailing" to "disabled",
                "ktlint_compose_content-slot-reused" to "disabled",
                "ktlint_compose_state-param-check" to "disabled",
            ),
        )
        licenseHeaderFile(licenseHeader)
    }
    kotlinGradle {
        target("**/*.gradle.kts")
        targetExclude("**/build/**")
        // Build scripts have no package line; the header goes before the first top-level statement.
        licenseHeaderFile(licenseHeader, "^(import|plugins|pluginManagement|rootProject|dependencyResolutionManagement)")
    }
}
