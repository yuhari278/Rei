package app.tunebox

import android.app.Application
import app.tunebox.di.appModules
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class TuneboxApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@TuneboxApplication)
            modules(appModules)
        }
    }
}
