package app.tunebox.di

import app.tunebox.core.data.MusicRepository
import app.tunebox.core.innertube.InnerTubeClient
import app.tunebox.core.player.PlayerConnection
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

private val networkModule = module {
    single { OkHttpClient.Builder().build() }
    single { Json { ignoreUnknownKeys = true } }
    single { InnerTubeClient(http = get(), json = get()) }
}

private val dataModule = module {
    single { MusicRepository(get()) }
}

private val playerModule = module {
    single { PlayerConnection(androidContext()) }
}

val appModules = listOf(networkModule, dataModule, playerModule)
