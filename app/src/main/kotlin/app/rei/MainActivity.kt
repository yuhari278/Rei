package app.rei

import app.rei.core.player.ACTION_OPEN_PLAYER
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.MutableStateFlow
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rei.core.data.Settings
import app.rei.core.data.ThemeMode
import app.rei.core.player.PlayerConnection
import app.rei.core.ui.ReiTheme
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {
    private val player: PlayerConnection by inject()
    private val settings: Settings by inject()

    /** Counts requests to open Now Playing (the notification or a widget was tapped). */
    private val openPlayerRequests = MutableStateFlow(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Not again when the activity is recreated (rotation): the player's state was kept.
        if (savedInstanceState == null) handle(intent)
        enableEdgeToEdge()
        setContent {
            val themeMode by settings.themeMode.collectAsStateWithLifecycle(ThemeMode.SYSTEM)
            val dark = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Status and navigation bar icons follow the app's theme, not the phone's.
            DisposableEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            ReiTheme(darkTheme = dark) {
                val openPlayer by openPlayerRequests.collectAsStateWithLifecycle()
                ReiApp(player, openPlayerRequest = openPlayer)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        if (intent?.action == ACTION_OPEN_PLAYER) openPlayerRequests.update { it + 1 }
    }

    override fun onStart() {
        super.onStart()
        player.connect()
    }

    override fun onStop() {
        player.release()
        super.onStop()
    }
}
