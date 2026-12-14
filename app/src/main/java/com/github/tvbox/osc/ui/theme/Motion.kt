package com.github.tvbox.osc.ui.theme

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

object MotionSpec {
    const val FULL_DURATION_MS = 180
    const val REDUCED_DURATION_MS = 120
    const val DISABLED_DURATION_MS = 0
    const val STAGGER_MS = 20
    const val SPRING_DAMPING_RATIO = 0.85f
    const val PRESS_SCALE = 0.97f

    fun duration(level: Int): Int = when (level) {
        0 -> FULL_DURATION_MS
        1 -> REDUCED_DURATION_MS
        else -> DISABLED_DURATION_MS
    }
}

class BlinkMotion internal constructor(val level: Int) {
    val durationMillis: Int = MotionSpec.duration(level)
    val pressScale: Float = if (level == 2) 1f else MotionSpec.PRESS_SCALE

    fun <T> spec(): AnimationSpec<T> = when (level) {
        0 -> spring(
            dampingRatio = MotionSpec.SPRING_DAMPING_RATIO,
            stiffness = Spring.StiffnessMediumLow
        )
        2 -> snap()
        else -> tween(durationMillis = durationMillis)
    }

    fun <T> enterSpec(delayMillis: Int = 0): AnimationSpec<T> = tween(
        durationMillis = durationMillis,
        delayMillis = if (level == 2) 0 else delayMillis
    )

    fun stagger(index: Int): Int = if (level == 0) index * MotionSpec.STAGGER_MS else 0
}
