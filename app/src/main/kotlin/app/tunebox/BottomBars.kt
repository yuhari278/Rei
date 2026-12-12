package app.tunebox

import app.tunebox.core.ui.Motion
import app.tunebox.core.ui.popOnChange
import androidx.compose.animation.animateColorAsState
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import app.tunebox.core.model.MiniPlayerStyle
import app.tunebox.core.ui.isWide
import androidx.compose.material3.VerticalDivider
import androidx.compose.foundation.layout.IntrinsicSize
import app.tunebox.core.ui.Artwork
import app.tunebox.core.ui.MiniPlayer
import app.tunebox.core.ui.R as UiR
import kotlinx.coroutines.delay

/** One tab of the tab bar. */
internal class TabItem(
    val label: String,
    @DrawableRes val icon: Int,
    val selected: Boolean,
    val onClick: () -> Unit,
)

/** The song playing, as the bottom bars show it. */
internal class NowPlayingBar(
    val title: String,
    val artist: String?,
    val artworkUrl: String?,
    val isPlaying: Boolean,
    val isLoading: Boolean,
    val error: String?,
    val onTogglePlay: () -> Unit,
    val onOpen: () -> Unit,
    val hasNext: Boolean,
    val onNext: () -> Unit,
    val hasPrevious: Boolean,
    val onPrevious: () -> Unit,
    /** How far into the song, 0 to 1; read on a timer, as the position isn't an event. */
    val progress: () -> Float,
    /** For the bar and its cover, which Now Playing's opening animation grows from. */
    val placeModifier: Modifier = Modifier,
    val artworkModifier: Modifier = Modifier,
    /** A drag up the bar pulls Now Playing open with the finger (px, down positive), then settles (px/s). */
    val onDrag: (Float) -> Unit = {},
    val onDragEnd: (Float) -> Unit = {},
)

/** The mini player's corner radius in [style], then its cover's: Now Playing grows out of these. */
internal fun sheetCorners(style: MiniPlayerStyle): Pair<Dp, Dp> = when (style) {
    MiniPlayerStyle.PILLS -> 22.dp to 6.dp
    MiniPlayerStyle.CARD -> 26.dp to 6.dp
    MiniPlayerStyle.BUBBLE -> TAB_BAR_HEIGHT / 2 to BUBBLE_ARTWORK / 2
}

/**
 * The mini player and the tabs, floating over the page, in one of three [style]s. With
 * nothing playing ([nowPlaying] null) all three are just the tab pill. When the screen is
 * wide (sideways), the song and the tabs sit side by side rather than stacked, so the bars
 * take one row of the little height there is.
 */
@Composable
internal fun BottomBars(style: MiniPlayerStyle, tabs: List<TabItem>, nowPlaying: NowPlayingBar?, modifier: Modifier = Modifier) {
    val outer = modifier.fillMaxWidth().navigationBarsPadding().padding(top = 6.dp, bottom = 10.dp)
    val wide = isWide()
    when {
        nowPlaying == null -> Box(outer.padding(horizontal = SIDE_GAP), contentAlignment = Alignment.Center) {
            TabPill(tabs, if (wide) Modifier.width(WIDE_TABS) else Modifier.fillMaxWidth())
        }
        wide && style == MiniPlayerStyle.PILLS -> Row(
            outer.padding(horizontal = SIDE_GAP),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val shape = RoundedCornerShape(22.dp)
            SongBar(nowPlaying, Modifier.weight(1f).shadow(6.dp, shape), shape, barColor())
            TabPill(tabs, Modifier.width(WIDE_TABS))
        }
        wide && style == MiniPlayerStyle.CARD -> {
            val shape = RoundedCornerShape(26.dp)
            Row(
                outer
                    .padding(horizontal = SIDE_GAP)
                    .shadow(6.dp, shape)
                    .clip(shape)
                    .background(barColor())
                    .height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SongBar(nowPlaying, Modifier.weight(1f), RoundedCornerShape(0.dp), Color.Transparent)
                VerticalDivider(
                    Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                )
                Row(Modifier.width(WIDE_TABS).height(TAB_BAR_HEIGHT)) {
                    tabs.forEach { TabButton(it, Modifier.weight(1f)) }
                }
            }
        }
        style == MiniPlayerStyle.PILLS -> Column(
            outer,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val shape = RoundedCornerShape(22.dp)
            SongBar(nowPlaying, Modifier.padding(horizontal = SIDE_GAP).shadow(6.dp, shape), shape, barColor())
            TabPill(tabs, Modifier.fillMaxWidth().padding(horizontal = SIDE_GAP))
        }
        style == MiniPlayerStyle.CARD -> {
            val shape = RoundedCornerShape(26.dp)
            Column(
                outer
                    .padding(horizontal = SIDE_GAP)
                    .shadow(6.dp, shape)
                    .clip(shape)
                    .background(barColor()),
            ) {
                SongBar(nowPlaying, Modifier, RoundedCornerShape(0.dp), Color.Transparent)
                HorizontalDivider(
                    Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                )
                Row(Modifier.fillMaxWidth().height(TAB_BAR_HEIGHT)) {
                    tabs.forEach { TabButton(it, Modifier.weight(1f)) }
                }
            }
        }
        else -> Row(outer.padding(horizontal = SIDE_GAP), verticalAlignment = Alignment.CenterVertically) {
            TabPill(tabs, Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Bubble(nowPlaying)
        }
    }
}

@Composable
private fun barColor() = MaterialTheme.colorScheme.surfaceContainerHighest

@Composable
private fun SongBar(song: NowPlayingBar, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape, color: Color) {
    MiniPlayer(
        title = song.title,
        artist = song.artist,
        isPlaying = song.isPlaying,
        onTogglePlay = song.onTogglePlay,
        artworkUrl = song.artworkUrl,
        isLoading = song.isLoading,
        error = song.error,
        onClick = song.onOpen,
        shape = shape,
        color = color,
        artworkModifier = song.artworkModifier,
        modifier = modifier.then(song.placeModifier).pullUpToOpen(song).swipeToSkip(song),
    )
}

/** Drag the bar up and Now Playing comes up with the finger. */
@Composable
private fun Modifier.pullUpToOpen(song: NowPlayingBar): Modifier {
    val state = rememberDraggableState { song.onDrag(it) }
    return draggable(state, Orientation.Vertical, onDragStopped = { song.onDragEnd(it) })
}

/**
 * Swipe the song left for the next one, right for the previous one, like a card: it
 * follows the finger, and past [SKIP_SWIPE] (or flung) it skips; short of it, it springs
 * back. Screen readers get the same as actions.
 */
@Composable
private fun Modifier.swipeToSkip(song: NowPlayingBar): Modifier {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val threshold = with(LocalDensity.current) { SKIP_SWIPE.toPx() }
    val springBack = remember { Motion.spatial<Float>() }
    val dragState = rememberDraggableState { delta ->
        // Against the end of the queue it only gives a little.
        val resisted = if ((delta < 0 && !song.hasNext) || (delta > 0 && !song.hasPrevious)) delta / 4 else delta
        scope.launch { offset.snapTo(offset.value + resisted) }
    }
    return this
        .semantics {
            customActions = listOfNotNull(
                if (song.hasPrevious) CustomAccessibilityAction("Previous song") { song.onPrevious(); true } else null,
                if (song.hasNext) CustomAccessibilityAction("Next song") { song.onNext(); true } else null,
            )
        }
        .graphicsLayer {
            translationX = offset.value
            alpha = 1f - (abs(offset.value) / (threshold * 4)).coerceAtMost(0.4f)
        }
        .draggable(
            state = dragState,
            orientation = Orientation.Horizontal,
            onDragStopped = { velocity ->
                val moved = offset.value
                val skip = when {
                    (moved < -threshold || velocity < -FLING_VELOCITY) && song.hasNext -> song.onNext
                    (moved > threshold || velocity > FLING_VELOCITY) && song.hasPrevious -> song.onPrevious
                    else -> null
                }
                if (skip != null) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    skip()
                }
                offset.animateTo(0f, springBack)
            },
        )
}

/**
 * The tabs as a floating pill across the screen, the tabs sharing its width. No highlight
 * plate: the selected tab is at full strength, the others fade back.
 */
@Composable
private fun TabPill(tabs: List<TabItem>, modifier: Modifier) {
    val pill = RoundedCornerShape(percent = 50)
    Row(
        modifier
            .height(TAB_BAR_HEIGHT)
            .shadow(6.dp, pill)
            .clip(pill)
            .background(barColor()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { TabButton(it, Modifier.weight(1f)) }
    }
}

@Composable
private fun TabButton(tab: TabItem, modifier: Modifier) {
    val color by animateColorAsState(
        MaterialTheme.colorScheme.onSurface.let { if (tab.selected) it else it.copy(alpha = 0.55f) },
        Motion.effects(),
        label = "tabColor",
    )
    Column(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(percent = 50))
            .selectable(selected = tab.selected, role = Role.Tab, onClick = tab.onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painterResource(tab.icon),
            contentDescription = null,
            tint = color,
            // A small pop as a tab is chosen.
            modifier = Modifier.size(20.dp).popOnChange(tab.selected) { it },
        )
        Text(tab.label, color = color, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/**
 * The song as a round cover with a ring showing how far in it is. Tap opens the player;
 * hold to play or pause. Paused, the cover dims and shows a play sign.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(song: NowPlayingBar) {
    var progress by remember { mutableFloatStateOf(song.progress()) }
    LaunchedEffect(song.isPlaying, song.title) {
        progress = song.progress()
        while (song.isPlaying) {
            delay(500)
            progress = song.progress()
        }
    }
    val haptics = LocalHapticFeedback.current
    val ring = if (song.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Box(
        Modifier
            .then(song.placeModifier)
            .pullUpToOpen(song)
            .size(TAB_BAR_HEIGHT)
            .shadow(6.dp, CircleShape)
            .clip(CircleShape)
            .background(barColor())
            .combinedClickable(
                onClick = song.onOpen,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    song.onTogglePlay()
                },
            )
            .semantics { contentDescription = "${song.title}, ${if (song.isPlaying) "playing" else "paused"}" },
        contentAlignment = Alignment.Center,
    ) {
        if (song.isLoading) {
            CircularProgressIndicator(Modifier.fillMaxSize().padding(2.dp), color = ring, strokeWidth = 3.dp)
        } else {
            CircularProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxSize().padding(2.dp),
                color = ring,
                trackColor = ring.copy(alpha = 0.15f),
                strokeWidth = 3.dp,
                gapSize = 0.dp,
            )
        }
        Box(song.artworkModifier.size(BUBBLE_ARTWORK).clip(CircleShape), contentAlignment = Alignment.Center) {
            Artwork(url = song.artworkUrl, size = BUBBLE_ARTWORK)
            if (!song.isPlaying && !song.isLoading) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
                Icon(
                    painterResource(UiR.drawable.ic_play),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

private val TAB_BAR_HEIGHT = 58.dp

/** The tabs' width beside the song when the screen is wide: room for three, no more. */
private val WIDE_TABS = 320.dp
/** How far to swipe the mini player to skip a song. */
private val SKIP_SWIPE = 96.dp

/** A swipe this fast (px/s) skips even when short. */
private const val FLING_VELOCITY = 1500f

/** Space between the bars and the screen's sides. */
private val SIDE_GAP = 12.dp
private val BUBBLE_ARTWORK = 44.dp
