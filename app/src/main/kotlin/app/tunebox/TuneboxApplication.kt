package app.tunebox

import android.app.Application
import app.tunebox.core.data.AccountRepository
import app.tunebox.core.innertube.VisitorData
import app.tunebox.core.player.NowPlaying
import app.tunebox.di.appModules
import app.tunebox.widget.PlayerWidget
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class TuneboxApplication : Application() {
    private companion object {
        const val WIDGET_UPDATE_DELAY_MS = 300L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@TuneboxApplication)
            modules(appModules)
        }
        // The first song needs a visitor ID, which means loading music.youtube.com:
        // get it now, while the user is still searching, not when they tap play.
        val visitorData: VisitorData = get()
        scope.launch { runCatching { visitorData.get() } }
        // Refresh the account's name and photo, and notice if YouTube ended the session.
        val accounts: AccountRepository = get()
        scope.launch { accounts.refresh() }
        // Keep the home-screen players showing what's playing.
        val nowPlaying: NowPlaying = get()
        scope.launch {
            nowPlaying.info.collectLatest {
                delay(WIDGET_UPDATE_DELAY_MS) // a song change brings a few updates at once
                PlayerWidget.updateAll(this@TuneboxApplication)
            }
        }
    }
}
