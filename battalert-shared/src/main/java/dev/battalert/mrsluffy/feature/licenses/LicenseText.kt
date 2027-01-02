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

/**
 * Reflows plain-text licenses that are hard-wrapped at ~80 columns so they read naturally on a
 * phone: blank lines separate paragraphs, line breaks inside a paragraph become spaces.
 */
object LicenseText {
    sealed interface Paragraph {
        val text: String

        /** The centered title block at the top (kept line by line). */
        data class Title(override val text: String) : Paragraph

        /** "TERMS AND CONDITIONS ..." or "END OF TERMS AND CONDITIONS". */
        data class Heading(override val text: String) : Paragraph

        data class Body(override val text: String) : Paragraph
    }

    private val blankLine = Regex("\\n\\s*\\n")
    private val whitespace = Regex("\\s+")

    fun paragraphs(raw: String): List<Paragraph> {
        val blocks = raw.replace("\r\n", "\n").trim().split(blankLine).map { it.trim('\n') }.filter { it.isNotBlank() }
        return blocks.mapIndexed { index, block ->
            if (index == 0) {
                Paragraph.Title(block.lines().joinToString("\n") { it.trim() })
            } else {
                val text = block.replace(whitespace, " ").trim()
                if (isHeading(text)) Paragraph.Heading(text) else Paragraph.Body(text)
            }
        }
    }

    /** Short all-caps lines are section headings; numbered clauses stay body text with their number. */
    private fun isHeading(text: String): Boolean = text.length <= 80 && text.any { it.isLetter() } && text == text.uppercase()
}
