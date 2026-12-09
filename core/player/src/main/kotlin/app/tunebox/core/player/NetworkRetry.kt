package app.tunebox.core.player

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** Whether [this] is a failure a working connection would fix: a timeout, no route, a dropped connection. */
internal fun Throwable.isNetworkFailure(): Boolean {
    if (this is PlaybackException && errorCode in NETWORK_ERROR_CODES) return true
    return generateSequence(this) { it.cause }.take(MAX_CAUSES).any {
        it is InterruptedIOException || // includes SocketTimeoutException
            it is UnknownHostException ||
            it is ConnectException ||
            it is NoRouteToHostException ||
            it is SocketException ||
            it is SSLException
    }
}

private val NETWORK_ERROR_CODES = setOf(
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
)

private const val MAX_CAUSES = 8

/**
 * Keeps retrying a song that fails to load because of the network, waiting a little
 * longer each time (1, 2, 4, then 8 seconds), for about a minute before giving up. ExoPlayer
 * otherwise gives up after 3 quick tries, so a short drop or a slow network stops the music.
 * Other failures are handled as ExoPlayer would.
 */
@OptIn(UnstableApi::class)
internal class NetworkRetryPolicy : DefaultLoadErrorHandlingPolicy(RETRIES) {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorInfo): Long {
        if (!loadErrorInfo.exception.isNetworkFailure()) return super.getRetryDelayMsFor(loadErrorInfo)
        val doublings = (loadErrorInfo.errorCount - 1).coerceIn(0, 3)
        return FIRST_DELAY_MS shl doublings
    }

    private companion object {
        const val RETRIES = 8
        const val FIRST_DELAY_MS = 1_000L
    }
}
