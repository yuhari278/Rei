package app.tunebox.widget

import androidx.glance.appwidget.action.actionStartActivity as actionStartActivityWithIntent
import app.tunebox.core.player.ACTION_OPEN_PLAYER
import androidx.glance.LocalContext
import android.content.Intent
import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.updateAll
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.compose.runtime.collectAsState
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.tunebox.MainActivity
import app.tunebox.core.player.NowPlaying
import app.tunebox.core.player.PlaybackService
import app.tunebox.core.ui.R
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * The player on the home screen: the song and play/pause, previous and next. [large] adds
 * the artwork and room for longer titles. Tapping anywhere else opens the app.
 */
abstract class PlayerWidget(private val large: Boolean) : GlanceAppWidget(), KoinComponent {
    private val nowPlaying: NowPlaying by inject()

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val info by nowPlaying.info.collectAsState()
            GlanceTheme { Content(info) }
        }
    }

    @Composable
    private fun Content(info: NowPlaying.Info) {
        // On a song, opens Now Playing, like the notification; otherwise just the app.
        val openApp = if (info.hasMedia) {
            actionStartActivityWithIntent(Intent(LocalContext.current, MainActivity::class.java).setAction(ACTION_OPEN_PLAYER))
        } else {
            actionStartActivity<MainActivity>()
        }
        Row(
            GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .cornerRadius(20.dp)
                .background(GlanceTheme.colors.widgetBackground)
                .padding(if (large) 12.dp else 8.dp)
                .clickable(openApp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val artSize = if (large) 96.dp else 44.dp
            val art = info.artwork
            if (art != null) {
                Image(ImageProvider(art), contentDescription = null, modifier = GlanceModifier.size(artSize).cornerRadius(10.dp))
            } else {
                Box(
                    GlanceModifier.size(artSize).cornerRadius(10.dp).background(GlanceTheme.colors.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        ImageProvider(R.drawable.ic_library),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
                    )
                }
            }
            Spacer(GlanceModifier.width(12.dp))
            Column(GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    info.title ?: "Tunebox",
                    maxLines = if (large) 2 else 1,
                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                )
                Text(
                    if (info.hasMedia) info.artist.orEmpty() else "Tap to play music",
                    maxLines = 1,
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
                )
                if (large) {
                    Spacer(GlanceModifier.height(8.dp))
                    Controls(info, GlanceModifier.fillMaxWidth())
                }
            }
            if (!large) Controls(info, GlanceModifier)
        }
    }

    @Composable
    private fun Controls(info: NowPlaying.Info, modifier: GlanceModifier) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Button(R.drawable.ic_skip_previous, "Previous", info, PlayerAction.PREVIOUS)
            Button(
                if (info.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                if (info.isPlaying) "Pause" else "Play",
                info,
                PlayerAction.TOGGLE,
            )
            Button(R.drawable.ic_skip_next, "Next", info, PlayerAction.NEXT)
        }
    }

    @Composable
    private fun Button(icon: Int, label: String, info: NowPlaying.Info, command: String) {
        // With nothing to play, the buttons open the app like the rest of the widget.
        val action = if (info.hasMedia) {
            actionRunCallback<PlayerAction>(actionParametersOf(PlayerAction.COMMAND to command))
        } else {
            actionStartActivity<MainActivity>()
        }
        Image(
            ImageProvider(icon),
            contentDescription = label,
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurface),
            modifier = GlanceModifier.size(40.dp).padding(8.dp).cornerRadius(20.dp).clickable(action),
        )
    }

    companion object {
        /** Redraw every player widget on the home screen. */
        suspend fun updateAll(context: Context) {
            SmallPlayerWidget().updateAll(context)
            LargePlayerWidget().updateAll(context)
        }
    }
}

/** One row: the song and the controls. */
class SmallPlayerWidget : PlayerWidget(large = false)

/** The artwork beside the song and the controls. */
class LargePlayerWidget : PlayerWidget(large = true)

/** Play/pause, previous and next from a widget, through the playback service's session. */
class PlayerAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val command = parameters[COMMAND] ?: return
        // A widget click's context can't bind to services; the app's can.
        val app = context.applicationContext
        // Controllers live on the main thread.
        withContext(Dispatchers.Main) {
            val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
            val controller = MediaController.Builder(app, token).buildAsync().await()
            try {
                when (command) {
                    TOGGLE -> if (controller.playWhenReady) {
                        controller.pause()
                    } else {
                        if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
                        controller.play()
                    }
                    NEXT -> controller.seekToNext()
                    PREVIOUS -> controller.seekToPrevious()
                }
                // Let the command reach the service before letting go.
                delay(RELEASE_DELAY_MS)
            } finally {
                controller.release()
            }
        }
    }

    companion object {
        val COMMAND = ActionParameters.Key<String>("command")
        const val TOGGLE = "toggle"
        const val NEXT = "next"
        const val PREVIOUS = "previous"
        private const val RELEASE_DELAY_MS = 500L
    }
}

private suspend fun <T> ListenableFuture<T>.await(): T = suspendCancellableCoroutine { continuation ->
    addListener(
        {
            try {
                continuation.resume(get())
            } catch (e: Exception) {
                continuation.resumeWithException(e.cause ?: e)
            }
        },
        MoreExecutors.directExecutor(),
    )
    continuation.invokeOnCancellation { cancel(false) }
}

class SmallPlayerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SmallPlayerWidget()
}

class LargePlayerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LargePlayerWidget()
}
