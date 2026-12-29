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
package dev.battalert.mrsluffy.designsystem

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/**
 * Material 3 motion tokens and the shared-axis (X) transition used between screens.
 * Forward: the new screen slides in from the end while fading in; the old one slides toward the
 * start while fading out. Back is the mirror image, so direction always matches navigation.
 */
object BattAlertMotion {
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    private const val DURATION_MS = 400
    private const val EXIT_MS = 200
    private val Offset = 30.dp

    fun forward(density: Density): ContentTransform = sharedAxisX(density, forward = true)

    fun backward(density: Density): ContentTransform = sharedAxisX(density, forward = false)

    private fun sharedAxisX(density: Density, forward: Boolean): ContentTransform {
        val offsetPx = with(density) { Offset.roundToPx() }
        val sign = if (forward) 1 else -1
        val enter = slideInHorizontally(tween(DURATION_MS, easing = EmphasizedDecelerate)) { sign * offsetPx } +
            fadeIn(tween(DURATION_MS - EXIT_MS, delayMillis = EXIT_MS / 2, easing = EmphasizedDecelerate))
        val exit = slideOutHorizontally(tween(DURATION_MS, easing = EmphasizedAccelerate)) { -sign * offsetPx } +
            fadeOut(tween(EXIT_MS, easing = EmphasizedAccelerate))
        return enter togetherWith exit
    }
}
