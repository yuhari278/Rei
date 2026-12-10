package app.tunebox.core.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring

/**
 * The app's motion, so its animations move alike: springs with the values of Material 3
 * Expressive's motion scheme (not yet public in the Material library used here).
 * Spatial specs move and resize things; effects specs fade and recolor them, and never
 * overshoot.
 */
object Motion {
    /** Moving or resizing something: a soft settle with a little bounce. */
    fun <T> spatial(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.8f, stiffness = 380f)

    /** A small, quick change of size, like a control reacting to a touch. */
    fun <T> fastSpatial(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.6f, stiffness = 800f)

    /** Color and opacity. */
    fun <T> effects(): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 1600f)
}
