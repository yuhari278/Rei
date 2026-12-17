package app.rei.core.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.util.Log
import okhttp3.OkHttpClient

/**
 * Starts afresh when the phone moves to another network (Wi-Fi to mobile data or back).
 *
 * YouTube makes each song link for the address that asked for it, and refuses it from any
 * other. Mobile data often stays connected after Wi-Fi comes back, so a connection to
 * youtube.com opened on mobile data keeps working there: links asked for over it were made
 * for mobile data, the audio came over Wi-Fi, and every song was refused until the app
 * restarted. So on a switch, close the idle connections and forget the saved links.
 */
class NetworkSwitches(
    private val context: Context,
    private val http: OkHttpClient,
    private val streams: StreamUrlCache,
) {
    fun watch() {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            private var current: Network? = null

            override fun onAvailable(network: Network) {
                val previous = current
                current = network
                if (previous == null || previous == network) return
                Log.i("Rei", "network changed: dropping connections and saved song links")
                http.connectionPool.evictAll()
                streams.forgetAll()
            }
        })
    }
}
