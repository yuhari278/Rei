package app.tunebox.feature.nowplaying

import androidx.compose.foundation.layout.width
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ButtonDefaults
import app.tunebox.core.player.SleepTimer
import android.os.SystemClock
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import app.tunebox.core.ui.TextButton
import androidx.compose.material3.AlertDialog
import app.tunebox.core.ui.LocalSongActions
import app.tunebox.core.ui.LocalDownloadStates
import app.tunebox.core.model.DownloadStatus
import app.tunebox.core.ui.Motion
import app.tunebox.core.ui.PlayPauseIcon
import app.tunebox.core.ui.rememberBigCover
import app.tunebox.core.ui.popOnChange
import androidx.compose.runtime.MutableLongState
import android.widget.Toast
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import app.tunebox.core.ui.isWide
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import app.tunebox.core.ui.FilledIconButton
import androidx.compose.material3.Icon
import app.tunebox.core.ui.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.material3.SliderDefaults
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.tunebox.core.model.Lyrics
import app.tunebox.core.model.LyricsRequest
import kotlinx.coroutines.CancellationException
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tunebox.core.innertube.resizedThumbnail
import app.tunebox.core.player.PlayerConnection
import app.tunebox.core.player.RepeatMode
import app.tunebox.core.ui.R
import app.tunebox.core.ui.formatDuration
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The full-screen player: big artwork, a seek bar and the transport controls. */
@OptIn(ExperimentalMaterial3Api::class) // the seek bar's own track
@Composable
fun NowPlayingScreen(
    player: PlayerConnection,
    onCollapse: () -> Unit,
    onOpenArtist: (browseId: String) -> Unit,
    modifier: Modifier = Modifier,
    /** Whether the song is liked; null hides the button (signed out, or still loading). */
    liked: Boolean? = null,
    onToggleLike: () -> Unit = {},
    /** Looks a song's lyrics up; null hides the lyrics button. */
    loadLyrics: (suspend (LyricsRequest) -> Lyrics?)? = null,
    /** Lyrics in place of the artwork; kept by the caller so they stay open next time. */
    lyricsOpen: Boolean = false,
    onLyricsOpenChange: (Boolean) -> Unit = {},
    /**
     * For the big artwork: the player's opening animation measures it, and hides it while a
     * copy flies between it and the mini player.
     */
    artworkModifier: Modifier = Modifier,
    /**
     * On screen. While it isn't, nothing ticks and no lyrics are looked up. Read here, so
     * the screen opening or closing doesn't redraw whoever shows it.
     */
    isActive: () -> Boolean = { true },
    /** Fully open and still, rather than opening or closing: only then can the queue be pulled up. */
    isSettledOpen: () -> Boolean = { true },
) {
    // Watched inside effects only: opening or closing mustn't rebuild the screen mid-animation.
    val activeNow by rememberUpdatedState(isActive)
    val state by player.state.collectAsStateWithLifecycle()
    val queue = rememberQueueSheet(enabled = isSettledOpen)
    // The queue is built once, shortly after the player first opens and its opening has
    // settled, and then kept: building it takes a moment, better spent once while the
    // player sits still than mid-swipe or on every opening. Closing the player puts the
    // queue away (hidden, it catches neither touches nor Back).
    var queueBuilt by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        snapshotFlow { activeNow() }.collectLatest { active ->
            if (active) {
                delay(QUEUE_BUILD_DELAY_MS)
                queueBuilt = true
            } else {
                queue.snapClosed()
            }
        }
    }
    val songId = state.queue.getOrNull(state.currentIndex)?.songId
    var lyrics by remember(songId) { mutableStateOf<LyricsState>(LyricsState.Loading) }
    var lyricsTries by remember(songId) { mutableIntStateOf(0) }
    // Wait for the song's length (or its failure): it's how LRCLIB tells versions apart.
    val lengthKnown = state.durationMs != null || state.error != null
    LaunchedEffect(lyricsOpen, songId, lengthKnown, lyricsTries) {
        val load = loadLyrics ?: return@LaunchedEffect
        snapshotFlow { activeNow() }.first { it }
        if (!lyricsOpen || songId == null || !lengthKnown || lyrics !in listOf(LyricsState.Loading, LyricsState.Failed)) return@LaunchedEffect
        lyrics = LyricsState.Loading
        lyrics = try {
            load(LyricsRequest(songId, state.title.orEmpty(), state.artist, state.album, state.durationMs))
                ?.let { LyricsState.Loaded(it) } ?: LyricsState.None
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LyricsState.Failed
        }
    }

    // The background takes the artwork's main color, fading into the theme's surface.
    val surface = MaterialTheme.colorScheme.surface
    val artworkColor = rememberArtworkColor(state.artworkUrl)
    val tint by animateColorAsState(
        (artworkColor ?: surface).copy(alpha = 0.45f).compositeOver(surface),
        label = "artworkTint",
    )

    // The position isn't an event, so read it on a timer while this screen is up. Only the
    // seek bar and lyrics read it, so only they redraw as it ticks, not the whole screen.
    val position = remember { mutableLongStateOf(0L) }
    LaunchedEffect(state.isPlaying, state.title) {
        // Not while the queue covers the player: nothing of it is on screen then.
        snapshotFlow { activeNow() && queue.progress < 1f }.collectLatest { active ->
            while (active) {
                position.longValue = player.positionMs()
                if (!state.isPlaying) break
                delay(250)
            }
        }
    }

    Box(modifier.fillMaxSize().onSizeChanged { queue.distance = it.height.toFloat() }) {
    Surface(
        Modifier
            .fillMaxSize()
            .swipeUpForQueue(queue)
            // Steps back a little as the queue comes up over it, and isn't drawn under it.
            .graphicsLayer {
                val progress = queue.progress
                val scale = 1f - 0.06f * progress
                scaleX = scale
                scaleY = scale
                alpha = if (progress >= 1f) 0f else 1f
            },
        color = surface,
    ) {
        // The player's pieces: stacked in portrait, side by side when the screen is wide (a
        // phone turned sideways), where a stack would push the controls off the bottom.
        val actions: @Composable () -> Unit = {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCollapse) {
                    Icon(painterResource(R.drawable.ic_expand_more), contentDescription = "Close player")
                }
                // No title: the song's own is right below, and the buttons need the room.
                Spacer(Modifier.weight(1f))
                val context = LocalContext.current
                if (liked != null) {
                    IconButton(onClick = onToggleLike) {
                        Icon(
                            painterResource(if (liked) R.drawable.ic_thumb_up else R.drawable.ic_thumb_up_outline),
                            contentDescription = if (liked) "Remove like" else "Like",
                            tint = if (liked) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                            modifier = Modifier.popOnChange(liked) { it },
                        )
                    }
                }
                if (songId != null) DownloadButton(songId, player)
                if (loadLyrics != null) {
                    IconButton(onClick = { onLyricsOpenChange(!lyricsOpen) }) {
                        val lyricsTint by animateColorAsState(
                            if (lyricsOpen) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                            Motion.effects(),
                            label = "lyricsTint",
                        )
                        Icon(
                            painterResource(R.drawable.ic_lyrics),
                            contentDescription = if (lyricsOpen) "Hide lyrics" else "Lyrics",
                            tint = lyricsTint,
                            modifier = Modifier.popOnChange(lyricsOpen) { it },
                        )
                    }
                }
                IconButton(onClick = {
                    player.startRadio()
                    Toast.makeText(context, "Up next: songs like this one", Toast.LENGTH_SHORT).show()
                }) {
                    Icon(painterResource(R.drawable.ic_radio), contentDescription = "Start radio")
                }
                IconButton(onClick = queue::open) {
                    Icon(painterResource(R.drawable.ic_queue), contentDescription = "Queue")
                }
            }
        }
        // The cover, or the lyrics in its place, filling [place].
        val cover: @Composable (place: Modifier) -> Unit = { place ->
            if (lyricsOpen) {
                LyricsPane(
                    state = lyrics,
                    positionMs = { position.longValue },
                    onSeek = { ms ->
                        player.seekTo(ms)
                        position.longValue = ms
                    },
                    onRetry = { lyricsTries++ },
                    modifier = place,
                )
            } else {
                AsyncImage(
                    model = rememberBigCover(state.artworkUrl),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = artworkModifier
                        .then(place)
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(ARTWORK_CORNER))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            }
        }
        val details: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    state.title ?: "",
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = state.error?.let { "Can't play: $it" }
                    ?: listOfNotNull(state.artist, state.album).joinToString(" • ")
                val artistId = state.artistId?.takeIf { state.error == null }
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (state.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (artistId != null) Modifier.clickable { onOpenArtist(artistId) } else Modifier,
                )
            }
        }
        val controls: @Composable () -> Unit = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SeekBar(position, state.durationMs, onSeek = player::seekTo)
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ToggleButton(
                        icon = R.drawable.ic_shuffle,
                        description = if (state.shuffle) "Shuffle on" else "Shuffle off",
                        active = state.shuffle,
                        onClick = player::toggleShuffle,
                    )
                    IconButton(
                        onClick = player::previous,
                        modifier = Modifier.size(56.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_skip_previous), contentDescription = "Previous", Modifier.size(36.dp))
                    }
                    // Square-ish while playing, round while paused: the button itself says which.
                    val playCorner by animateDpAsState(if (state.isPlaying) 22.dp else 36.dp, Motion.fastSpatial(), label = "playCorner")
                    FilledIconButton(
                        onClick = player::togglePlayPause,
                        modifier = Modifier.size(72.dp),
                        shape = RoundedCornerShape(playCorner),
                    ) {
                        if (state.isLoading) {
                            CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp, color = MaterialTheme.colorScheme.onPrimary)
                        } else {
                            PlayPauseIcon(state.isPlaying, Modifier.size(40.dp))
                        }
                    }
                    IconButton(
                        onClick = player::next,
                        enabled = state.hasNext,
                        modifier = Modifier.size(56.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_skip_next), contentDescription = "Next", Modifier.size(36.dp))
                    }
                    ToggleButton(
                        icon = if (state.repeat == RepeatMode.ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
                        description = when (state.repeat) {
                            RepeatMode.OFF -> "Repeat off"
                            RepeatMode.ALL -> "Repeat all"
                            RepeatMode.ONE -> "Repeat one"
                        },
                        active = state.repeat != RepeatMode.OFF,
                        onClick = player::cycleRepeat,
                    )
                }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SleepTimerButton(player.sleepTimer)
                    SpeedButton(state.speed, player::setSpeed)
                }
            }
        }
        val background = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(tint, surface)))
            .systemBarsPadding()
            .padding(horizontal = 24.dp)
        if (!isWide()) {
            Column(background, horizontalAlignment = Alignment.CenterHorizontally) {
                actions()
                if (lyricsOpen) {
                    cover(Modifier.weight(1f).fillMaxWidth().padding(bottom = 16.dp))
                } else {
                    Spacer(Modifier.weight(0.5f))
                    cover(Modifier.fillMaxWidth())
                    Spacer(Modifier.weight(0.5f))
                }
                details()
                Spacer(Modifier.height(16.dp))
                controls()
                Spacer(Modifier.weight(0.4f))
            }
        } else {
            Row(background, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                // The cover as tall as the screen allows; lyrics get half the width.
                cover(
                    if (lyricsOpen) Modifier.weight(1f).fillMaxHeight().padding(vertical = 16.dp)
                    else Modifier.fillMaxHeight().padding(vertical = 16.dp),
                )
                // Spread out to fill the height, and scrollable should a small screen not fit it all.
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        actions()
                        details()
                        controls()
                    }
                }
            }
        }
    }

    QueueLayer(player, queue, built = queueBuilt)
    }
}

/**
 * The seek bar and the times under it. It reads [position] itself, so its ticking redraws
 * just this, not the rest of the player.
 */
@OptIn(ExperimentalMaterial3Api::class) // the seek bar's own track
@Composable
private fun SeekBar(position: MutableLongState, duration: Long?, onSeek: (Long) -> Unit) {
    // While dragging, the slider shows the finger, not the player.
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val positionMs = position.longValue
    val fraction = when {
        dragging -> dragFraction
        duration != null -> (positionMs.toFloat() / duration).coerceIn(0f, 1f)
        else -> 0f
    }
    // Thin while it plays; held or dragged, it thickens so you can see where you are.
    val seekInteraction = remember { MutableInteractionSource() }
    val seekPressed by seekInteraction.collectIsPressedAsState()
    val seekHeld = dragging || seekPressed
    val seekMotion = remember { Motion.fastSpatial<Dp>() }
    val seekTrackHeight by animateDpAsState(if (seekHeld) 14.dp else 5.dp, seekMotion, label = "seekTrack")
    val seekThumbHeight by animateDpAsState(if (seekHeld) 30.dp else 18.dp, seekMotion, label = "seekThumb")
    Slider(
        value = fraction,
        onValueChange = {
            dragging = true
            dragFraction = it
        },
        onValueChangeFinished = {
            if (duration != null) {
                val target = (dragFraction * duration).toLong()
                onSeek(target)
                position.longValue = target
            }
            dragging = false
        },
        enabled = duration != null,
        interactionSource = seekInteraction,
        thumb = {
            SliderDefaults.Thumb(
                interactionSource = seekInteraction,
                enabled = duration != null,
                thumbSize = DpSize(4.dp, seekThumbHeight),
            )
        },
        track = { sliderState ->
            SliderDefaults.Track(
                sliderState = sliderState,
                enabled = duration != null,
                modifier = Modifier.height(seekTrackHeight),
                drawStopIndicator = null,
            )
        },
        modifier = Modifier.fillMaxWidth(),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        val shownMs = if (dragging && duration != null) (dragFraction * duration).toLong() else positionMs
        Text(formatDuration(shownMs), style = MaterialTheme.typography.labelMedium)
        Text(duration?.let(::formatDuration) ?: "--:--", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ToggleButton(icon: Int, description: String, active: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        val tint by animateColorAsState(
            if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            Motion.effects(),
            label = "toggleTint",
        )
        Icon(
            painterResource(icon),
            contentDescription = description,
            tint = tint,
            modifier = Modifier.popOnChange(active) { it },
        )
    }
}

/** The artwork's dominant color, once it has loaded; null before that or without artwork. */
@Composable
private fun rememberArtworkColor(url: String?): Color? {
    val context = LocalContext.current
    var color by remember(url) { mutableStateOf<Color?>(null) }
    LaunchedEffect(url) {
        if (url == null) return@LaunchedEffect
        val request = ImageRequest.Builder(context)
            .data(resizedThumbnail(url, 120))
            .allowHardware(false) // Palette reads the pixels.
            .build()
        val bitmap = (context.imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap() ?: return@LaunchedEffect
        val palette = withContext(Dispatchers.Default) { Palette.from(bitmap).generate() }
        val swatch = palette.vibrantSwatch ?: palette.dominantSwatch ?: return@LaunchedEffect
        color = Color(swatch.rgb)
    }
    return color
}

/**
 * Download the song that's playing: a progress ring while it downloads, a tick once it's on
 * the phone (tap it to remove the download, after asking). Nothing without download actions.
 */
@Composable
private fun DownloadButton(songId: String, player: PlayerConnection) {
    val actions = LocalSongActions.current ?: return
    val status = LocalDownloadStates.current[songId]
    val context = LocalContext.current
    var confirmingRemove by remember(songId) { mutableStateOf(false) }
    when (status?.state) {
        DownloadStatus.State.DONE -> IconButton(onClick = { confirmingRemove = true }) {
            Icon(
                painterResource(R.drawable.ic_download_done),
                contentDescription = "Remove download",
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        DownloadStatus.State.QUEUED, DownloadStatus.State.DOWNLOADING -> Box(
            Modifier.size(48.dp).semantics { contentDescription = "Downloading" },
            contentAlignment = Alignment.Center,
        ) {
            val percent = status.percent
            if (percent != null && percent > 0f) {
                CircularProgressIndicator(progress = { percent / 100f }, modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
            } else {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
            }
        }
        else -> IconButton(onClick = {
            val song = player.currentSong() ?: return@IconButton
            actions.download(song)
            Toast.makeText(context, "Downloading", Toast.LENGTH_SHORT).show()
        }) {
            Icon(painterResource(R.drawable.ic_download), contentDescription = "Download")
        }
    }
    if (confirmingRemove) {
        AlertDialog(
            onDismissRequest = { confirmingRemove = false },
            title = { Text("Remove download?") },
            text = { Text("It will play online again, which needs a connection.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmingRemove = false
                    player.currentSong()?.let(actions.removeDownload)
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmingRemove = false }) { Text("Cancel") } },
        )
    }
}

/** "Sleep timer", or how long until it stops, under the controls; opens the choices. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepTimerButton(timer: SleepTimer, modifier: Modifier = Modifier) {
    val state by timer.state.collectAsStateWithLifecycle()
    var choosing by remember { mutableStateOf(false) }
    // A countdown, ticking each second while one is set.
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(state) {
        while (state is SleepTimer.State.At) {
            now = SystemClock.elapsedRealtime()
            delay(1_000L - now % 1_000L)
        }
    }
    val active = state != SleepTimer.State.Off
    val label = when (val s = state) {
        SleepTimer.State.Off -> "Sleep timer"
        SleepTimer.State.EndOfSong -> "Stops after this song"
        is SleepTimer.State.At -> "Stops in ${formatDuration(s.remainingMs(now))}"
    }
    TextButton(
        onClick = { choosing = true },
        modifier = modifier,
        colors = ButtonDefaults.textButtonColors(
            contentColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    ) {
        Icon(painterResource(R.drawable.ic_bedtime), contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
    if (choosing) {
        ModalBottomSheet(onDismissRequest = { choosing = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.padding(bottom = 16.dp)) {
                Text(
                    "Stop playing",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
                )
                @Composable
                fun choice(text: String, action: () -> Unit) = Text(
                    text,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            choosing = false
                            action()
                        }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                )
                SLEEP_MINUTES.forEach { minutes ->
                    choice(if (minutes < 60) "In $minutes minutes" else "In ${minutes / 60} hour${if (minutes > 60) "s" else ""}") {
                        timer.stopIn(minutes)
                    }
                }
                choice("At the end of this song") { timer.stopAtEndOfSong() }
                if (active) choice("Turn off timer") { timer.cancel() }
            }
        }
    }
}

private val SLEEP_MINUTES = listOf(15, 30, 45, 60, 120)

/** The playback speed ("1×"), under the controls; opens the speeds to pick from. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedButton(speed: Float, onSpeed: (Float) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    val changed = speed != 1f
    TextButton(
        onClick = { choosing = true },
        colors = ButtonDefaults.textButtonColors(
            contentColor = if (changed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        modifier = Modifier.semantics { contentDescription = "Playback speed ${speedLabel(speed)}" },
    ) {
        Text(speedLabel(speed))
    }
    if (choosing) {
        ModalBottomSheet(onDismissRequest = { choosing = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.padding(bottom = 16.dp)) {
                Text(
                    "Playback speed",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
                )
                SPEEDS.forEach { option ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                choosing = false
                                onSpeed(option)
                            }
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (option == 1f) "Normal" else speedLabel(option),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        if (option == speed) {
                            Icon(painterResource(R.drawable.ic_check), contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

/** "1×", "1.25×", "0.5×". */
private fun speedLabel(speed: Float): String = "${speed.toBigDecimal().stripTrailingZeros().toPlainString()}×"

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/** The big artwork's corners; the opening animation rounds its flying copy to match. */
val ARTWORK_CORNER = 12.dp

/**
 * The queue over the player, with the dim behind it. Its own function, so the sheet coming
 * and going recomposes just this, not the whole player. Built (hidden) once [built], so the
 * first swipe up doesn't have to build it mid-gesture.
 */
@Composable
private fun QueueLayer(player: PlayerConnection, queue: QueueSheet, built: Boolean) {
    val shown = queue.isShown
    if (shown) {
        // Back follows the finger: the queue slides down a little while the gesture is
        // made, goes on letting go, and comes back up if it's cancelled.
        PredictiveBackHandler { gesture ->
            try {
                gesture.collect { queue.backPreview(it.progress) }
                queue.close()
            } catch (e: CancellationException) {
                queue.open()
                throw e
            }
        }
        // The dim above a part-way sheet: a tap puts the queue away and a drag moves it,
        // rather than reaching the player underneath.
        Spacer(
            Modifier
                .fillMaxSize()
                .pointerInput(queue) { detectTapGestures { queue.close() } }
                .dragQueue(queue)
                .drawBehind {
                    val progress = queue.progress
                    if (progress < 1f) drawRect(Color.Black.copy(alpha = 0.4f * progress))
                },
        )
    }
    if (!built && !shown) return
    QueueScreen(
        player = player,
        sheet = queue,
        modifier = Modifier
            // While hidden, out of reach of TalkBack and of a keyboard's focus; once up,
            // announced as its own pane.
            .then(
                if (shown) {
                    Modifier.semantics { paneTitle = "Queue" }
                } else {
                    Modifier
                        .clearAndSetSemantics {}
                        .focusProperties { onEnter = { cancelFocusChange() } }
                        .focusGroup()
                },
            )
            .graphicsLayer {
                val progress = queue.progress
                // Below the screen, and not drawn, while hidden.
                translationY = (1f - progress) * size.height
                alpha = if (progress > 0f) 1f else 0f
                // Rounded while it's a sheet being pulled (all four corners: a plain rounded
                // rectangle clips cheaply, and the bottom ones are off-screen), square once
                // it fills the screen, with no clipping as the list scrolls.
                if (progress < 1f) {
                    shape = RoundedCornerShape(QUEUE_CORNER * (1f - progress))
                    clip = true
                } else {
                    clip = false
                }
            },
    )
}

private val QUEUE_CORNER = 28.dp

/** After the player opens, how long until the queue is built: past the opening animation. */
private const val QUEUE_BUILD_DELAY_MS = 700L
