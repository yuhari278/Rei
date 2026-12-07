package app.tunebox.core.innertube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * An anonymous YouTube visitor ID, read once from music.youtube.com and then cached.
 * The player endpoint wants one even without sign-in (ytm-rs: `ytmapi.rs`, `read_web`).
 */
class VisitorData(private val http: OkHttpClient) {
    private val mutex = Mutex()

    @Volatile
    private var cached: String? = null

    suspend fun get(): String = cached ?: mutex.withLock { cached ?: fetch().also { cached = it } }

    private suspend fun fetch(): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(InnerTubeClient.ORIGIN)
            .header("User-Agent", WEB_USER_AGENT)
            // Skips the EU cookie-consent interstitial.
            .header("Cookie", "SOCS=CAISAiAD")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("music.youtube.com: HTTP ${response.code}")
            val fromCookie = response.headers("Set-Cookie").firstNotNullOfOrNull { cookie ->
                cookie.substringBefore(';')
                    .takeIf { it.startsWith("__Secure-YEC=") }
                    ?.removePrefix("__Secure-YEC=")
                    ?.takeIf { it.isNotEmpty() }
            }
            fromCookie
                ?: between(response.body.string(), "\"VISITOR_DATA\":\"", "\"")
                ?: throw IOException("no visitor data on music.youtube.com")
        }
    }

    companion object {
        const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"

        internal fun between(text: String, start: String, end: String): String? {
            val from = text.indexOf(start).takeIf { it >= 0 }?.plus(start.length) ?: return null
            val to = text.indexOf(end, from).takeIf { it >= 0 } ?: return null
            return text.substring(from, to)
        }
    }
}
