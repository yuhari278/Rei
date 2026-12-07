package app.tunebox.di

import app.tunebox.core.data.MusicRepository
import app.tunebox.core.innertube.InnerTubeClient
import app.tunebox.core.innertube.VisitorData
import app.tunebox.core.player.PlayerConnection
import app.tunebox.core.player.StreamUrlCache
import app.tunebox.core.stream.NewPipeResolver
import app.tunebox.core.stream.StreamResolverChain
import app.tunebox.core.stream.VisionOsResolver
import app.tunebox.core.stream.YouTubePlayer
import app.tunebox.feature.search.SearchViewModel
import android.util.Log
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

private val networkModule = module {
    single { OkHttpClient.Builder().build() }
    single { Json { ignoreUnknownKeys = true } }
    single { InnerTubeClient(http = get(), json = get()) }
    single { VisitorData(get()) }
}

private val streamModule = module {
    single { YouTubePlayer(get(), get(), get<VisitorData>()::get) }
    // Progressive resolvers only for now; the HLS fallback needs an HLS media source.
    single {
        StreamUrlCache(
            StreamResolverChain(
                listOf(VisionOsResolver(get()), NewPipeResolver(get())),
                log = { Log.i("Tunebox", it) },
            ),
        )
    }
}

private val dataModule = module {
    single { MusicRepository(get()) }
}

private val playerModule = module {
    single { PlayerConnection(androidContext()) }
}

private val viewModelModule = module {
    viewModel { SearchViewModel(get()) }
}

val appModules = listOf(networkModule, streamModule, dataModule, playerModule, viewModelModule)
