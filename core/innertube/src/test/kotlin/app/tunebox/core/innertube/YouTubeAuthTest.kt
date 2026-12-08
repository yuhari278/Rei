package app.tunebox.core.innertube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Expected hashes computed independently with Python's hashlib (made-up cookie values). */
class YouTubeAuthTest {
    private val origin = "https://music.youtube.com"
    private val now = 1_700_000_000L

    @Test
    fun parsesCookieHeader() {
        val cookies = YouTubeAuth.parseCookies("SID=x; SAPISID=abc/DEF ;HSID=y=z")
        assertEquals("abc/DEF", cookies["SAPISID"])
        assertEquals("y=z", cookies["HSID"])
    }

    @Test
    fun buildsSapisidHash() {
        assertEquals(
            "SAPISIDHASH 1700000000_e01d02cf367d3d97a8bb84d4164d4f89ec596c0a",
            YouTubeAuth.authorization("SID=x; SAPISID=abc/DEF", origin, now),
        )
    }

    @Test
    fun addsFirstAndThirdPartyVariants() {
        val header = YouTubeAuth.authorization(
            "SAPISID=abc/DEF; __Secure-1PAPISID=one1p; __Secure-3PAPISID=three3p",
            origin,
            now,
        )
        assertEquals(
            "SAPISIDHASH 1700000000_e01d02cf367d3d97a8bb84d4164d4f89ec596c0a " +
                "SAPISID1PHASH 1700000000_6db939aaf694d1fa178f5e494a5b715663387287 " +
                "SAPISID3PHASH 1700000000_3b89b9334aae5d9a48bd3d8b4bb5e005c8aef772",
            header,
        )
    }

    @Test
    fun signedOutCookieHasNoHeader() {
        assertNull(YouTubeAuth.authorization("VISITOR_INFO1_LIVE=abc; YSC=def", origin, now))
        assertFalse(YouTubeAuth.isSignedIn("VISITOR_INFO1_LIVE=abc"))
        assertTrue(YouTubeAuth.isSignedIn("__Secure-3PAPISID=three3p"))
    }
}
