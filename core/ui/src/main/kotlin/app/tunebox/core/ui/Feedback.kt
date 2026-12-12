package app.tunebox.core.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext

/**
 * Shrinks to [pressedScale] while [interactionSource] is pressed and springs back on release,
 * so a tap is felt as well as seen. Pass the same source the clickable uses, and put this
 * before the element's clip and background so they shrink with it.
 */
fun Modifier.pressScale(interactionSource: InteractionSource, pressedScale: Float = 0.9f): Modifier =
    this then DipElement(interactionSource, 1f - pressedScale)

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
        scale.snapTo(0.85f)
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
            (scaleIn(Motion.fastSpatial(), initialScale = 0.85f) + fadeIn(Motion.effects()))
                .togetherWith(scaleOut(Motion.effects(), targetScale = 0.85f) + fadeOut(Motion.effects()))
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

/**
 * The app's press effect for plain clickable rows (anything using the theme's indication):
 * the row dips slightly and a soft highlight comes over it while pressed. The dip is about
 * the same few pixels whatever the size, so a full-width row barely moves and a small one
 * clearly does. Set as LocalIndication by TuneboxTheme; Material's buttons use [pressScale]
 * via Buttons.kt, as Material draws their ripple itself.
 *
 * One drawing step for both: the highlight is drawn here rather than by Material's ripple,
 * as two drawing steps on one row each draw the row (it showed twice while pressed).
 */
object PressDip : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        DipNode(interactionSource, dip = null, highlight = true)

    // Required by the interface; one shared instance, so identity.
    override fun equals(other: Any?) = other === this

    override fun hashCode() = System.identityHashCode(this)
}

private data class DipElement(val source: InteractionSource, val dip: Float) : ModifierNodeElement<DipNode>() {
    override fun create() = DipNode(source, dip)

    override fun update(node: DipNode) = node.update(source, dip)
}

/** Material's state layers: the content color at 10% pressed or focused, 8% under a mouse. */
private const val HIGHLIGHT_ALPHA = 0.1f
private const val HOVER_ALPHA = 0.08f

/**
 * Shrinks what it draws while [source] is pressed: by [dip] (0.1 = to 90%), or by about
 * [DIP] when null; with [highlight], also tints it like a Material surface when pressed,
 * focused (keyboard) or under a mouse. Done while drawing, so it costs nothing at rest and
 * adds no layer.
 */
private class DipNode(
    private var source: InteractionSource,
    private var dip: Float?,
    private val highlight: Boolean = false,
) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    /** 0 at rest, 1 fully pressed (overshooting below 0 as it springs back); made on the first press. */
    private var press: Animatable<Float, AnimationVector1D>? = null
    private var watching: Job? = null
    private var focused = 0
    private var hovered = 0

    fun update(source: InteractionSource, dip: Float) {
        this.dip = dip
        if (source == this.source) return
        this.source = source
        if (isAttached) watch()
    }

    override fun onAttach() = watch()

    override fun onDetach() = clear()

    override fun onReset() = clear()

    /** Back to rest: a list row reused for another song starts flat, not half-dipped. */
    private fun clear() {
        press = null
        focused = 0
        hovered = 0
    }

    private fun watch() {
        watching?.cancel()
        clear()
        if (isAttached) invalidateDraw()
        watching = coroutineScope.launch {
            var moving: Job? = null
            source.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        // Drawing reads the animation from here on; until now there was none to read.
                        val press = press ?: Animatable(0f).also {
                            press = it
                            invalidateDraw()
                        }
                        moving?.cancel()
                        moving = launch { press.animateTo(1f, Motion.press()) }
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        val press = press ?: return@collect
                        // A quick tap still dips all the way before springing back, so it's seen.
                        val dipping = moving
                        moving = launch {
                            dipping?.join()
                            press.animateTo(0f, Motion.release())
                        }
                    }
                    is FocusInteraction.Focus -> steady { focused++ }
                    is FocusInteraction.Unfocus -> steady { focused-- }
                    is HoverInteraction.Enter -> steady { hovered++ }
                    is HoverInteraction.Exit -> steady { hovered-- }
                }
            }
        }
    }

    /** Focus and hover only tint, and only where this draws the highlight (Material buttons draw their own). */
    private inline fun steady(change: () -> Unit) {
        if (!highlight) return
        change()
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        val amount = press?.value ?: 0f
        val steady = when {
            focused > 0 -> HIGHLIGHT_ALPHA
            hovered > 0 -> HOVER_ALPHA
            else -> 0f
        }
        if (amount == 0f && steady == 0f) {
            drawContent()
            return
        }
        val most = dip ?: (DIP.toPx() / maxOf(size.width, size.height, 1f)).coerceAtMost(MAX_DIP)
        scale(1f - most * amount) {
            this@draw.drawContent()
            if (highlight) {
                val tint = currentValueOf(LocalContentColor)
                drawRect(tint, alpha = maxOf(steady, HIGHLIGHT_ALPHA * amount.coerceIn(0f, 1f)))
            }
        }
    }
}

private val DIP = 10.dp
private const val MAX_DIP = 0.08f

/**
 * Three bouncing bars marking the song that's playing; they settle low and still while it's
 * paused, and stop animating then. Drawn only, so their bouncing never recomposes anything.
 */
@Composable
fun PlayingBars(playing: Boolean, modifier: Modifier = Modifier, color: Color = LocalContentColor.current) {
    val levels = remember { List(3) { Animatable(BAR_REST) } }
    LaunchedEffect(playing) {
        levels.forEachIndexed { bar, level ->
            launch {
                if (!playing) {
                    level.animateTo(BAR_REST, Motion.effects())
                    return@launch
                }
                delay(bar * 130L)
                val bounce = tween<Float>(BAR_MS[bar], easing = FastOutSlowInEasing)
                while (true) {
                    // With animations turned off on the phone they'd flick every frame:
                    // they stand still instead, the playing song marked by the dim cover.
                    if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
                        level.snapTo(BAR_REST)
                        delay(STILL_CHECK_MS)
                        continue
                    }
                    level.animateTo(1f, bounce)
                    level.animateTo(BAR_REST, bounce)
                }
            }
        }
    }
    Canvas(modifier) {
        // Bar, gap, bar, gap, bar.
        val width = size.width / 5
        for (bar in 0..2) {
            val height = size.height * levels[bar].value
            drawRoundRect(
                color,
                topLeft = Offset(bar * 2 * width, size.height - height),
                size = Size(width, height),
                cornerRadius = CornerRadius(width / 2),
            )
        }
    }
}

private val BAR_MS = intArrayOf(420, 540, 470)

/** With animations off, how often to look whether they've been turned back on. */
private const val STILL_CHECK_MS = 1_000L

/** How tall the bars stand while paused: low, but still bars rather than dots. */
private const val BAR_REST = 0.45f
