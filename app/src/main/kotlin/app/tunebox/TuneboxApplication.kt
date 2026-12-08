package app.tunebox

import android.app.Application
import app.tunebox.core.data.AccountRepository
import app.tunebox.core.innertube.VisitorData
import app.tunebox.di.appModules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class TuneboxApplication : Application() {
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
    }
}
