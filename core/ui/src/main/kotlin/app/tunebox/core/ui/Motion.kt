package app.tunebox.core.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * The app's motion, so its animations move alike: springs with the values of Material 3
 * Expressive's motion scheme (not yet public in the Material library used here).
 * Spatial specs move and resize things; effects specs fade and recolor them, and never
 * overshoot. Bounce is kept small: a quarter at most, and none on things used all day.
 */
object Motion {
    /** Moving or resizing something: a soft settle with a little bounce. */
    fun <T> spatial(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.8f, stiffness = 380f)

    /** A small, quick change of size, like an icon swapping or a like popping. */
    fun <T> fastSpatial(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.75f, stiffness = 800f)

    /**
     * Strong ease-out: off at full speed, then a long gentle settle. For timed motion; never
     * ease in, as a slow start holds back the very moment the user is watching.
     */
    val EaseOut: Easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

    /** Pressing down on something: quick, so the tap is felt at once. */
    fun <T> press(): FiniteAnimationSpec<T> = tween(PRESS_MS, easing = EaseOut)

    /** Letting go: back up without wobbling, as it happens dozens of times a day. */
    fun <T> release(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.9f, stiffness = 900f)

    /** Color and opacity. */
    fun <T> effects(): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 1600f)
}

private const val PRESS_MS = 120
