package app.tunebox.feature.nowplaying

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.tunebox.core.ui.Motion
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The queue over Now Playing, which follows the finger: swipe up anywhere on the player to
 * pull it up, swipe its header (or the list, once at the top) down to put it away. A fast
 * flick finishes the move; a slow drag goes whichever way is nearer.
 *
 * [progress] is 0 when hidden and 1 when it covers the player. It's plain state, set
 * straight from the finger, so every frame of a drag shows exactly where the finger is.
 * It only moves while [enabled]: not while the player itself is still opening or closing.
 */
@Stable
internal class QueueSheet(
    private val scope: CoroutineScope,
    startUp: Boolean = false,
    val enabled: () -> Boolean,
) {
    var progress by mutableFloatStateOf(if (startUp) 1f else 0f)
        private set

    /** On screen at all: while it's hidden there's no queue to compose. */
    val isShown by derivedStateOf { progress > 0f }

    /** How far a finger travels for the whole move, in px: the player's height. */
    var distance = 1f

    private var settling: Job? = null

    /** Where the sheet was when the finger started moving it; null while no finger is. */
    private var dragFrom: Float? = null

    fun open() = animateTo(1f)

    fun close() = animateTo(0f)

    fun snapClosed() {
        settling?.cancel()
        dragFrom = null
        progress = 0f
    }

    /** A finger has started moving the sheet. */
    fun beginDrag() {
        settling?.cancel()
        dragFrom = progress
    }

    /** The finger moved [dy] px (down is positive). */
    fun dragBy(dy: Float) {
        if (!enabled()) return
        settling?.cancel()
        if (dragFrom == null) dragFrom = progress
        progress = (progress - dy / distance).coerceIn(0f, 1f)
    }

    /**
     * The back gesture, 0 to 1 as the finger moves: the sheet slides down a little, eased
     * like the system's own back previews, showing it's about to go.
     */
    fun backPreview(gesture: Float) {
        if (dragFrom == null) beginDrag()
        val from = dragFrom ?: return
        progress = from * (1f - BACK_PULL * Motion.EaseOut.transform(gesture))
    }

    /** The finger let go, moving at [velocity] px/s (down is positive). */
    fun settle(velocity: Float) {
        if (!enabled()) {
            snapClosed()
            return
        }
        // A quarter of the way is enough to go: up from closed, or down from open.
        val wasOpen = (dragFrom ?: progress) >= 0.5f
        dragFrom = null
        val target = when {
            velocity < -FLING -> 1f
            velocity > FLING -> 0f
            wasOpen -> if (progress > 1f - SWITCH_AT) 1f else 0f
            else -> if (progress > SWITCH_AT) 1f else 0f
        }
        animateTo(target, velocity)
    }

    private fun animateTo(target: Float, velocity: Float = 0f) {
        settling?.cancel()
        dragFrom = null
        settling = scope.launch {
            // No bounce: past 1 would only be clamped, and dipping back under it would show
            // the player behind for a frame.
            val spec = spring<Float>(stiffness = if (target == 1f) 420f else 500f)
            animate(progress, target, initialVelocity = -velocity / distance, animationSpec = spec) { value, _ ->
                progress = value.coerceIn(0f, 1f)
            }
        }
    }

    /**
     * For the queue's list: pulling down at its top lowers the sheet, and while the sheet is
     * partly down, scrolling up raises it again before the list moves.
     */
    val listScroll = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y >= 0f || progress >= 1f) return Offset.Zero
            dragBy(available.y)
            return Offset(0f, available.y)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
            dragBy(available.y)
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (progress >= 1f) {
                dragFrom = null
                return Velocity.Zero
            }
            settle(available.y)
            return available
        }
    }

    private companion object {
        /** px/s: faster than this, a flick decides where the sheet goes. */
        const val FLING = 1200f

        /** How far a slow drag has to go to switch between open and closed. */
        const val SWITCH_AT = 0.25f

        /** How far the back gesture pulls the sheet down before it's let go: its preview. */
        const val BACK_PULL = 0.15f
    }
}

@Composable
internal fun rememberQueueSheet(enabled: () -> Boolean): QueueSheet {
    val scope = rememberCoroutineScope()
    val enabledNow by rememberUpdatedState(enabled)
    // Whether it's up survives the screen being rebuilt (turning the phone), so the queue
    // is still there afterwards.
    var up by rememberSaveable { mutableStateOf(false) }
    val sheet = remember(scope) { QueueSheet(scope, startUp = up) { enabledNow() } }
    LaunchedEffect(sheet) { snapshotFlow { sheet.progress >= 0.5f }.collect { up = it } }
    return sheet
}

/**
 * Swiping up here pulls the queue up. Only upward swipes are taken: a downward one is left
 * for whatever's around it (closing the player), and lists inside scroll as usual.
 */
internal fun Modifier.swipeUpForQueue(sheet: QueueSheet): Modifier = dragSheet(sheet, upOnly = true)

/** Dragging here (the queue's header) moves the sheet up and down. */
internal fun Modifier.dragQueue(sheet: QueueSheet): Modifier = dragSheet(sheet, upOnly = false)

private fun Modifier.dragSheet(sheet: QueueSheet, upOnly: Boolean): Modifier = pointerInput(sheet, upOnly) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val tracker = VelocityTracker()
        tracker.addPointerInputChange(down)
        var overSlop = 0f
        val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
            if (sheet.enabled() && (!upOnly || over < 0f)) {
                change.consume()
                overSlop = over
            }
        } ?: return@awaitEachGesture
        // Every event, with the points batched inside it: a fast flick is only a few events.
        tracker.addPointerInputChange(start)
        sheet.beginDrag()
        sheet.dragBy(overSlop)
        verticalDrag(start.id) { change ->
            tracker.addPointerInputChange(change)
            sheet.dragBy(change.positionChange().y)
            change.consume()
        }
        // Let go, or the gesture was taken away (say, by the system): either way the sheet
        // goes to the nearer end rather than staying halfway.
        sheet.settle(tracker.calculateVelocity().y)
    }
}
