package app.tunebox.core.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource

/**
 * Shrinks a little while [interactionSource] is pressed and springs back on release, so a
 * tap is felt as well as seen. Pass the same source the clickable uses.
 */
@Composable
fun Modifier.pressScale(interactionSource: InteractionSource, pressedScale: Float = 0.9f): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) pressedScale else 1f, Motion.fastSpatial(), label = "pressScale")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Grows briefly each time [key] changes to [popWhen] (a like being added): a small
 * celebration that the tap did something. No pop on first showing.
 */
@Composable
fun <T> Modifier.popOnChange(key: T, popWhen: (T) -> Boolean = { true }): Modifier {
    val scale = remember { Animatable(1f) }
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(key) {
        if (first[0]) {
            first[0] = false
            return@LaunchedEffect
        }
        if (!popWhen(key)) return@LaunchedEffect
        scale.snapTo(0.7f)
        scale.animateTo(1f, Motion.fastSpatial())
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/** The play or pause sign, swapping with a quick turn-and-fade rather than a cut. */
@Composable
fun PlayPauseIcon(isPlaying: Boolean, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = isPlaying,
        transitionSpec = {
            (scaleIn(Motion.fastSpatial(), initialScale = 0.6f) + fadeIn(Motion.effects()))
                .togetherWith(scaleOut(Motion.effects(), targetScale = 0.6f) + fadeOut(Motion.effects()))
        },
        label = "playPause",
    ) { playing ->
        Icon(
            painter = painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
            contentDescription = if (playing) "Pause" else "Play",
            modifier = modifier,
        )
    }
}
