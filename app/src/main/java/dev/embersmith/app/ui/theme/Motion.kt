package dev.embersmith.app.ui.theme

import androidx.compose.animation.core.CubicBezierEasing

/**
 * Shared motion values. Short durations keep the UI responsive: the ember caret is the
 * only thing that loops; everything else settles quickly.
 */
object Motion {
    const val Quick = 160
    const val Standard = 240
    const val Emphasized = 320

    val Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}
