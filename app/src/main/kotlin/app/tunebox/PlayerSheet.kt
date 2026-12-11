package app.tunebox

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.tunebox.core.ui.rememberBigCover
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import androidx.activity.compose.PredictiveBackHandler
import kotlinx.coroutines.launch

/**
 * Now Playing's place between the mini player (0) and the full screen (1). One [progress]
 * drives everything: a tap animates it, a drag on either moves it with the finger, and the
 * back gesture pulls it a little before closing. The screen's outline grows out of the mini
 * player's, and the cover flies from its small spot to its big one.
 */
@Stable
internal class PlayerSheet(private val openState: MutableState<Boolean>, private val scope: CoroutineScope) {
    val progress = Animatable(if (openState.value) 1f else 0f)

    /** Where it's headed: open, or closed. Saved, so the player stays open across a rotation. */
    val isOpen: Boolean get() = openState.value

    /** On screen at all: open, or on its way in or out. */
    val isShown by derivedStateOf { openState.value || progress.value > 0f }

    // Where things are, in root pixels; the bars and Now Playing report them as they're laid out.
    var origin by mutableStateOf(Rect.Zero)
    var originCorner by mutableFloatStateOf(0f)
    var originArt by mutableStateOf<Rect?>(null)
    var originArtCorner by mutableFloatStateOf(0f)
    var targetArt by mutableStateOf<Rect?>(null)

    /** How far a drag goes from closed to open, in px. */
    var dragDistance = 1f

    /** While the cover flies between the two: both real covers hide behind the copy. */
    val flying: Boolean get() = progress.value.let { it > 0f && it != 1f } && originArt != null && targetArt != null

    fun open(velocity: Float = 0f) = animateTo(true, velocity)

    fun close(velocity: Float = 0f) = animateTo(false, velocity)

    /** Gone at once: nothing left to show (the queue was cleared). */
    fun snapClosed() {
        openState.value = false
        scope.launch { progress.snapTo(0f) }
    }

    /** A finger moved [deltaPx] down (positive) or up. */
    fun drag(deltaPx: Float) {
        scope.launch { progress.snapTo((progress.value - deltaPx / dragDistance).coerceIn(0f, 1f)) }
    }

    /** The finger let go, moving [velocityPx] px/s (down positive): finish the way it was going. */
    fun settle(velocityPx: Float) {
        val toOpen = when {
            velocityPx > FLING -> false
            velocityPx < -FLING -> true
            // Short drags undo: it takes a fifth of the way to change its mind.
            isOpen -> progress.value > 0.8f
            else -> progress.value > 0.2f
        }
        animateTo(toOpen, -velocityPx / dragDistance)
    }

    /** The back gesture, 0 to 1 as the finger moves: shrink a little toward the mini player. */
    fun backPreview(gesture: Float) {
        scope.launch { progress.snapTo(1f - BACK_PULL * gesture) }
    }

    private fun animateTo(open: Boolean, velocity: Float) {
        openState.value = open
        scope.launch {
            progress.animateTo(
                targetValue = if (open) 1f else 0f,
                // Opening settles with a touch of give; closing lands without bouncing past the bar.
                animationSpec = if (open) spring(dampingRatio = 0.85f, stiffness = 300f) else spring(dampingRatio = 1f, stiffness = 380f),
                initialVelocity = velocity,
            )
        }
    }

    private companion object {
        /** px/s: a flick this fast decides, however short. */
        const val FLING = 1800f
        const val BACK_PULL = 0.12f
    }
}

@Composable
internal fun rememberPlayerSheet(): PlayerSheet {
    val open = rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    return remember { PlayerSheet(open, scope) }
}

/**
 * For the app under Now Playing: skip drawing it while the player covers it all, so the
 * phone isn't drawing two screens for every frame of the seek bar or lyrics.
 */
internal fun Modifier.hiddenUnderSheet(sheet: PlayerSheet): Modifier = graphicsLayer {
    // A layer property, not a draw block: changing it each frame of the animation doesn't
    // re-record the whole page underneath, and the phone skips drawing a see-through layer.
    alpha = if (sheet.progress.value < 1f) 1f else 0f
}

/**
 * The back gesture while the player is open: it pulls the player down a little as the finger
 * moves, closes it on letting go, and springs back if the gesture is cancelled. Its own
 * composable, so the player opening or closing redraws only this, not the screen.
 */
@Composable
internal fun SheetBackHandler(sheet: PlayerSheet) {
    PredictiveBackHandler(enabled = sheet.isOpen) { gesture ->
        try {
            gesture.collect { sheet.backPreview(it.progress) }
            sheet.close()
        } catch (e: CancellationException) {
            sheet.open()
            throw e
        }
    }
}

/** Reports the mini player's place to [sheet]. */
internal fun Modifier.sheetOrigin(sheet: PlayerSheet): Modifier = onGloballyPositioned { sheet.origin = it.boundsInRoot() }

/** For the mini player's cover: reports its place, and hides it while its copy flies. */
internal fun Modifier.sheetOriginArt(sheet: PlayerSheet): Modifier = this
    .onGloballyPositioned { sheet.originArt = it.boundsInRoot() }
    .graphicsLayer { alpha = if (sheet.progress.value > 0f && sheet.targetArt != null) 0f else 1f }

/** For Now Playing's big cover: reports its place, and hides it while its copy flies. */
internal fun Modifier.sheetTargetArt(sheet: PlayerSheet): Modifier = this
    .onGloballyPositioned { sheet.targetArt = it.boundsInRoot() }
    .graphicsLayer { alpha = if (sheet.flying) 0f else 1f }

/**
 * Now Playing, growing out of the mini player. [barColor] is the mini player's own color,
 * which the outline starts as before the screen fades in through it; [screenColor] is what
 * it becomes. Everything reads [PlayerSheet.progress] while drawing, so a frame of the
 * animation redraws but never recomposes.
 */
@Composable
internal fun PlayerContainer(sheet: PlayerSheet, barColor: Color, screenColor: Color, content: @Composable () -> Unit) {
    val dragState = rememberDraggableState { sheet.drag(it) }
    Box(
        Modifier
            // Closed, it's still composed but takes no room, draws nothing and gets no touches.
            .layout { measurable, constraints ->
                if (!sheet.isShown) return@layout layout(0, 0) {}
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .fillMaxSize()
            .onSizeChanged { sheet.dragDistance = it.height * 0.75f }
            .graphicsLayer {
                val p = sheet.progress.value
                val full = Rect(0f, 0f, size.width, size.height)
                // With no mini player to grow from (just after a rotation), rise from the bottom.
                val from = sheet.origin.takeIf { it != Rect.Zero } ?: Rect(0f, size.height, size.width, size.height)
                // The corners straighten in the first part of the way, while it's small enough
                // for them to show: a rounded clip of a big area costs the GPU dearly.
                shape = RoundedRectAt(lerp(from, full, p), sheet.originCorner * (1f - p / SQUARE_BY).coerceIn(0f, 1f))
                clip = true
                // No shadow: recomputing one for an outline that changes every frame costs
                // more GPU time than the animation has.
            }
            .drawBehind {
                // The mini player's color, fading in over its contents, then becoming the screen's.
                val p = sheet.progress.value.coerceIn(0f, 1f)
                drawRect(lerp(barColor, screenColor, p), alpha = (p / 0.15f).coerceIn(0f, 1f))
            }
            .draggable(dragState, Orientation.Vertical, onDragStopped = { sheet.settle(it) }),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = ((sheet.progress.value - 0.3f) / 0.5f).coerceIn(0f, 1f)
                    // Fade each thing as it's drawn, rather than drawing the whole screen into
                    // a buffer first and fading that: much cheaper for a full-screen fade.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
        ) { content() }
    }
}

/**
 * The cover in flight between the mini player and Now Playing: the small cover (already
 * loaded for the mini player) with the big one over it once that's loaded. Laid out once at
 * the big cover's size, then moved and scaled while drawing.
 */
@Composable
internal fun FlyingArtwork(sheet: PlayerSheet, url: String?, targetCorner: Dp) {
    val target = sheet.targetArt ?: return
    if (sheet.originArt == null || url == null) return
    val density = LocalDensity.current
    val targetCornerPx = with(density) { targetCorner.toPx() }
    Box(
        Modifier
            .size(with(density) { target.width.toDp() }, with(density) { target.height.toDp() })
            .graphicsLayer {
                val origin = sheet.originArt ?: return@graphicsLayer
                val to = sheet.targetArt ?: return@graphicsLayer
                val p = sheet.progress.value
                alpha = if (sheet.flying) 1f else 0f
                val rect = lerp(origin, to, p)
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = rect.left
                translationY = rect.top
                scaleX = rect.width / to.width
                scaleY = rect.height / to.height
                // The clip is scaled with the cover, so undo that to get the corner wanted on screen.
                val corner = mix(sheet.originArtCorner, targetCornerPx, p.coerceIn(0f, 1f))
                shape = RoundedCornerShape(corner / scaleX.coerceAtLeast(0.01f))
                clip = true
            },
    ) {
        // The big cover's own request: the small one from memory until the sharp one is in.
        AsyncImage(rememberBigCover(url), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** How far open (0 to 1) the player's corners have become square. */
private const val SQUARE_BY = 0.5f

private fun mix(from: Float, to: Float, fraction: Float) = from + (to - from) * fraction

/** A rounded rectangle at [rect] inside the layer, rather than filling it. */
private class RoundedRectAt(private val rect: Rect, private val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        if (corner < 0.5f) Outline.Rectangle(rect) else Outline.Rounded(RoundRect(rect, CornerRadius(corner)))
}
