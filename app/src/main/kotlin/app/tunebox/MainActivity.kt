package app.tunebox

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.tunebox.core.player.PlayerConnection
import app.tunebox.core.ui.TuneboxTheme
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {
    private val player: PlayerConnection by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TuneboxTheme {
                TuneboxApp(player)
            }
        }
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
