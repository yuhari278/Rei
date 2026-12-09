package app.tunebox.core.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class NetworkRetryTest {
    @Test
    fun timeoutsAndNoConnectionAreNetworkFailures() {
        assertTrue(SocketTimeoutException("timeout").isNetworkFailure())
        assertTrue(UnknownHostException("music.youtube.com").isNetworkFailure())
    }

    @Test
    fun wrappedNetworkFailureIsFound() {
        assertTrue(IOException("resolving failed", SocketTimeoutException("timeout")).isNetworkFailure())
    }

    @Test
    fun otherFailuresAreNot() {
        assertFalse(IOException("HTTP 403").isNetworkFailure())
        assertFalse(IllegalStateException("bad response").isNetworkFailure())
    }
}
