package app.tunebox.di

import org.koin.android.ext.koin.androidApplication
import app.tunebox.feature.settings.EqualizerViewModel
import app.tunebox.core.player.SleepTimer
import app.tunebox.core.player.LoudnessStore
import app.tunebox.core.data.AccountRepository
import app.tunebox.core.data.AccountStore
import app.tunebox.core.data.MusicRepository
import app.tunebox.core.data.SearchHistory
import app.tunebox.core.data.SavedResponses
import app.tunebox.core.data.Settings
import app.tunebox.core.data.deviceCountry
import app.tunebox.core.data.LocalLibrary
import app.tunebox.core.innertube.InnerTubeClient
import app.tunebox.core.innertube.VisitorData
import app.tunebox.core.player.PlayerConnection
import app.tunebox.core.player.Downloads
import app.tunebox.core.player.Media3Database
import app.tunebox.core.player.NowPlaying
import app.tunebox.core.player.SongCache
import app.tunebox.core.player.StreamUrlCache
import app.tunebox.core.stream.NewPipeResolver
import app.tunebox.core.stream.StreamResolverChain
import app.tunebox.core.stream.VisionOsResolver
import app.tunebox.core.stream.YouTubePlayer
import app.tunebox.feature.artist.ArtistViewModel
import app.tunebox.feature.artist.GridViewModel
import app.tunebox.feature.collection.CollectionViewModel
import app.tunebox.feature.home.HomeViewModel
import app.tunebox.feature.library.DownloadsViewModel
import app.tunebox.feature.library.HistoryViewModel
import app.tunebox.feature.library.LibraryViewModel
import app.tunebox.feature.library.SongAccountViewModel
import app.tunebox.feature.search.SearchViewModel
import app.tunebox.feature.settings.LoginViewModel
import app.tunebox.feature.settings.SettingsViewModel
import android.util.Log
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import app.tunebox.core.innertube.LrcLibClient
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

private val networkModule = module {
    single { OkHttpClient.Builder().build() }
    single { Json { ignoreUnknownKeys = true } }
    single {
        val settings = get<Settings>()
        val visitor = get<VisitorData>()
        val phoneCountry = deviceCountry(androidContext())
        val accounts = get<AccountStore>()
        InnerTubeClient(
            http = get(),
            json = get(),
            locale = { InnerTubeClient.Locale(gl = settings.region.first() ?: phoneCountry) },
            visitorId = visitor::get,
            auth = {
                accounts.account.first()
                    ?.takeIf { !it.expired }
                    ?.let { InnerTubeClient.Auth(it.credentials.cookie, it.credentials.visitorData) }
            },
            onAuthRejected = accounts::markExpired,
        )
    }
    single { VisitorData(get()) }
}

private val streamModule = module {
    single { YouTubePlayer(get(), get(), get<VisitorData>()::get) }
    // Progressive resolvers only for now; the HLS fallback needs an HLS media source.
    single { LoudnessStore(androidContext()) }
    single {
        StreamUrlCache(
            StreamResolverChain(
                listOf(VisionOsResolver(get()), NewPipeResolver(get())),
                log = { Log.i("Tunebox", it) },
            ),
            loudness = get(),
        )
    }
}

private val dataModule = module {
    single { LrcLibClient(get()) }
    single { MusicRepository(get(), get(), SavedResponses(java.io.File(androidContext().cacheDir, "saved"))) }
    single { Settings(androidContext()) }
    single { SearchHistory(androidContext()) }
    single { AccountStore(androidContext()) }
    single { AccountRepository(get(), get()) }
    single { LocalLibrary.create(androidContext()) }
}

private val playerModule = module {
    single { SleepTimer() }
    single { PlayerConnection(androidContext(), get()) }
    single { Media3Database(androidContext()) }
    single { SongCache(androidContext(), get()) }
    single { NowPlaying() }
    single { Downloads(androidContext(), get(), get(), get(), get(), get(), get()) }
}

private val viewModelModule = module {
    viewModel { SearchViewModel(get(), get()) }
    viewModel { HomeViewModel(get(), get(), get(), get()) }
    viewModel { params -> CollectionViewModel(params.get(), get()) }
    viewModel { params -> ArtistViewModel(params.get(), get()) }
    viewModel { params -> GridViewModel(params.get(), get()) }
    viewModel { SettingsViewModel(get(), get(), get(), deviceCountry(androidContext())) }
    viewModel { LoginViewModel(get()) }
    viewModel { EqualizerViewModel(get(), androidApplication()) }
    viewModel { LibraryViewModel(get(), get(), get()) }
    viewModel { SongAccountViewModel(get(), get()) }
    viewModel { DownloadsViewModel(get(), get()) }
    viewModel { HistoryViewModel(get()) }
}

val appModules = listOf(networkModule, streamModule, dataModule, playerModule, viewModelModule)
