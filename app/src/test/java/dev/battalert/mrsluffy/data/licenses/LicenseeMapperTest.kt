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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LicenseeMapperTest {
    private val apache = SpdxLicense("Apache-2.0", "Apache License 2.0", "https://www.apache.org/licenses/LICENSE-2.0")

    @Test fun `artifacts sharing a name merge into one library`() {
        val libs = LicenseeMapper.toLibraries(
            listOf(
                LicenseeArtifact("androidx.core", "core", "1.20.0", "Core", listOf(apache)),
                LicenseeArtifact("androidx.core", "core-ktx", "1.20.0", "Core", listOf(apache)),
            ),
        )
        assertEquals(1, libs.size)
        assertEquals(2, libs.single().artifactCount)
        assertEquals("androidx.core:core", libs.single().coordinates)
        assertEquals(1, libs.single().licenses.size)
    }

    @Test fun `missing name falls back to artifact id without platform suffix`() {
        val lib = LicenseeMapper.toLibraries(listOf(LicenseeArtifact("g", "okio-jvm", "3", null, listOf(apache)))).single()
        assertEquals("okio", lib.name)
    }

    @Test fun `custom terms keep their name and have no spdx id`() {
        val lib = LicenseeMapper.toLibraries(
            listOf(
                LicenseeArtifact(
                    "com.google.mlkit",
                    "common",
                    "18",
                    "common",
                    unknownLicenses = listOf(UnknownLicense("ML Kit Terms of Service", "https://developers.google.com/ml-kit/terms")),
                ),
            ),
        ).single()
        assertEquals("ML Kit Terms of Service", lib.licenses.single().name)
        assertNull(lib.licenses.single().spdxId)
    }

    @Test fun `non web urls are dropped and libraries sort case-insensitively`() {
        val libs = LicenseeMapper.toLibraries(
            listOf(
                LicenseeArtifact("b", "b", "1", "beta", listOf(apache), scm = Scm("git@github.com:x/y.git")),
                LicenseeArtifact("a", "a", "1", "Alpha", listOf(apache), scm = Scm("https://github.com/x/a")),
            ),
        )
        assertEquals(listOf("Alpha", "beta"), libs.map { it.name })
        assertNull(libs[1].projectUrl)
        assertEquals("https://github.com/x/a", libs[0].projectUrl)
    }
}
