package app.rei.di

import org.koin.android.ext.koin.androidApplication
import app.rei.feature.settings.EqualizerViewModel
import app.rei.core.player.SleepTimer
import app.rei.core.player.LoudnessStore
import app.rei.core.data.AccountRepository
import app.rei.core.data.AccountStore
import app.rei.core.data.MusicRepository
import app.rei.core.data.SearchHistory
import app.rei.core.data.SavedResponses
import app.rei.core.data.Settings
import app.rei.core.data.deviceCountry
import app.rei.core.data.LocalLibrary
import app.rei.core.innertube.InnerTubeClient
import app.rei.core.innertube.VisitorData
import app.rei.core.player.PlayerConnection
import app.rei.core.player.Downloads
import app.rei.core.player.Media3Database
import app.rei.core.player.NowPlaying
import app.rei.core.player.SongCache
import app.rei.core.player.StreamUrlCache
import app.rei.core.stream.NewPipeResolver
import app.rei.core.stream.StreamResolverChain
import app.rei.core.stream.VisionOsResolver
import app.rei.core.stream.YouTubePlayer
import app.rei.feature.artist.ArtistViewModel
import app.rei.feature.artist.GridViewModel
import app.rei.feature.collection.CollectionViewModel
import app.rei.feature.home.HomeViewModel
import app.rei.feature.library.DownloadsViewModel
import app.rei.feature.library.HistoryViewModel
import app.rei.feature.library.LibraryViewModel
import app.rei.feature.library.SongAccountViewModel
import app.rei.feature.search.SearchViewModel
import app.rei.feature.settings.LoginViewModel
import app.rei.feature.settings.SettingsViewModel
import android.util.Log
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import app.rei.core.innertube.LrcLibClient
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
                log = { Log.i("Rei", it) },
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
