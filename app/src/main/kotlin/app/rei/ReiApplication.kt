package app.rei

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import okhttp3.OkHttpClient
import app.rei.core.data.AccountRepository
import app.rei.core.innertube.VisitorData
import app.rei.core.player.NetworkSwitches
import app.rei.core.player.NowPlaying
import app.rei.di.appModules
import app.rei.widget.PlayerWidget
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class ReiApplication : Application(), SingletonImageLoader.Factory {
    private companion object {
        const val WIDGET_UPDATE_DELAY_MS = 300L
        const val COVER_FADE_MS = 150
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Covers fade in rather than popping in, and load over the app's own HTTP client, so
     * they share its connections to YouTube's image servers.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { get<OkHttpClient>() })) }
        .crossfade(COVER_FADE_MS)
        .build()

    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@ReiApplication)
            modules(appModules)
        }
        // Song links only work on the network they were asked for on.
        NetworkSwitches(this, get(), get()).watch()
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
                PlayerWidget.updateAll(this@ReiApplication)
            }
        }
    }
}
