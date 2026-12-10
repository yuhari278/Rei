package app.tunebox.feature.nowplaying

import androidx.compose.foundation.layout.width
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ButtonDefaults
import app.tunebox.core.player.SleepTimer
import android.os.SystemClock
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import app.tunebox.core.ui.LocalSongActions
import app.tunebox.core.ui.LocalDownloadStates
import app.tunebox.core.model.DownloadStatus
import app.tunebox.core.ui.Motion
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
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
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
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
) {
    val state by player.state.collectAsStateWithLifecycle()
    var queueOpen by remember { mutableStateOf(false) }
    val songId = state.queue.getOrNull(state.currentIndex)?.songId
    var lyrics by remember(songId) { mutableStateOf<LyricsState>(LyricsState.Loading) }
    var lyricsTries by remember(songId) { mutableIntStateOf(0) }
    // Wait for the song's length (or its failure): it's how LRCLIB tells versions apart.
    val lengthKnown = state.durationMs != null || state.error != null
    LaunchedEffect(lyricsOpen, songId, lengthKnown, lyricsTries) {
        val load = loadLyrics ?: return@LaunchedEffect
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

    // Swipe down to close: the screen follows the finger, then closes or springs back.
    val scope = rememberCoroutineScope()
    val dragOffset = remember { Animatable(0f) }
    var screenHeight by remember { mutableIntStateOf(1) }
    val dragState = rememberDraggableState { delta ->
        scope.launch { dragOffset.snapTo((dragOffset.value + delta).coerceAtLeast(0f)) }
    }

    // The background takes the artwork's main color, fading into the theme's surface.
    val surface = MaterialTheme.colorScheme.surface
    val artworkColor = rememberArtworkColor(state.artworkUrl)
    val tint by animateColorAsState(
        (artworkColor ?: surface).copy(alpha = 0.45f).compositeOver(surface),
        label = "artworkTint",
    )

    // The position isn't an event, so read it on a timer while this screen is up.
    var positionMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(state.isPlaying, state.title) {
        while (true) {
            positionMs = player.positionMs()
            if (!state.isPlaying) break
            delay(250)
        }
    }
    // While dragging, the slider shows the finger, not the player.
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val duration = state.durationMs
    val fraction = when {
        dragging -> dragFraction
        duration != null -> (positionMs.toFloat() / duration).coerceIn(0f, 1f)
        else -> 0f
    }

    Box(modifier.fillMaxSize()) {
    Surface(
        Modifier
            .fillMaxSize()
            .onSizeChanged { screenHeight = it.height }
            .graphicsLayer { translationY = dragOffset.value }
            .draggable(
                state = dragState,
                orientation = Orientation.Vertical,
                onDragStopped = { velocity ->
                    if (dragOffset.value > screenHeight * 0.25f || velocity > 2000f) {
                        onCollapse()
                        dragOffset.snapTo(0f)
                    } else {
                        dragOffset.animateTo(0f)
                    }
                },
            ),
        color = surface,
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(tint, surface)))
                .systemBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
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
                        )
                    }
                }
                if (songId != null) DownloadButton(songId, player)
                if (loadLyrics != null) {
                    IconButton(onClick = { onLyricsOpenChange(!lyricsOpen) }) {
                        Icon(
                            painterResource(R.drawable.ic_lyrics),
                            contentDescription = if (lyricsOpen) "Hide lyrics" else "Lyrics",
                            tint = if (lyricsOpen) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                        )
                    }
                }
                IconButton(onClick = {
                    player.startRadio()
                    Toast.makeText(context, "Up next: songs like this one", Toast.LENGTH_SHORT).show()
                }) {
                    Icon(painterResource(R.drawable.ic_radio), contentDescription = "Start radio")
                }
                IconButton(onClick = { queueOpen = true }) {
                    Icon(painterResource(R.drawable.ic_queue), contentDescription = "Queue")
                }
            }

            if (lyricsOpen) {
                LyricsPane(
                    state = lyrics,
                    positionMs = positionMs,
                    onSeek = { ms ->
                        player.seekTo(ms)
                        positionMs = ms
                    },
                    onRetry = { lyricsTries++ },
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(bottom = 16.dp),
                )
            } else {
                Spacer(Modifier.weight(0.5f))
                AsyncImage(
                    model = state.artworkUrl?.let { resizedThumbnail(it, 720) },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Spacer(Modifier.weight(0.5f))
            }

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

            Spacer(Modifier.height(16.dp))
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
                        player.seekTo(target)
                        positionMs = target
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
                IconButton(onClick = player::previous, modifier = Modifier.size(56.dp)) {
                    Icon(painterResource(R.drawable.ic_skip_previous), contentDescription = "Previous", Modifier.size(36.dp))
                }
                FilledIconButton(onClick = player::togglePlayPause, modifier = Modifier.size(72.dp)) {
                    if (state.isLoading) {
                        CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Icon(
                            painterResource(if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                            contentDescription = if (state.isPlaying) "Pause" else "Play",
                            Modifier.size(40.dp),
                        )
                    }
                }
                IconButton(onClick = player::next, enabled = state.hasNext, modifier = Modifier.size(56.dp)) {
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
            SleepTimerButton(player.sleepTimer, Modifier.padding(top = 8.dp))
            Spacer(Modifier.weight(0.4f))
        }
    }

    AnimatedVisibility(visible = queueOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
        BackHandler { queueOpen = false }
        QueueScreen(player = player, onClose = { queueOpen = false })
    }
    }
}

@Composable
private fun ToggleButton(icon: Int, description: String, active: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Icon(
            painterResource(icon),
            contentDescription = description,
            tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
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
