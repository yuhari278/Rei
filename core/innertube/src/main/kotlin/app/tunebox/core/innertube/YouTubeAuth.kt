package app.tunebox.core.innertube

import java.security.MessageDigest

/**
 * Signed-in InnerTube requests carry the site's cookies plus an `Authorization` header
 * derived from the SAPISID cookies, the way music.youtube.com's own scripts build it
 * (ytm-rs: `ytmapi.rs`, `sapisid_hash`).
 */
object YouTubeAuth {
    /** A Cookie header value ("a=1; b=2") as a map. */
    fun parseCookies(cookie: String): Map<String, String> = cookie.split(';')
        .mapNotNull { part ->
            val name = part.substringBefore('=', "").trim()
            if (name.isEmpty()) null else name to part.substringAfter('=').trim()
        }
        .toMap()

    /** Whether [cookie] holds what a signed-in session needs. */
    fun isSignedIn(cookie: String): Boolean = parseCookies(cookie).let {
        it["SAPISID"] != null || it["__Secure-3PAPISID"] != null
    }

    /**
     * `SAPISIDHASH <t>_<sha1("<t> <SAPISID> <origin>")>`, plus the 1P and 3P variants when
     * those cookies are present; null if the cookie isn't a signed-in one.
     */
    fun authorization(cookie: String, origin: String, nowSeconds: Long): String? {
        val cookies = parseCookies(cookie)
        val sapisid = cookies["SAPISID"] ?: cookies["__Secure-3PAPISID"] ?: return null
        fun hash(scheme: String, value: String) = "$scheme ${nowSeconds}_${sha1("$nowSeconds $value $origin")}"
        return listOfNotNull(
            hash("SAPISIDHASH", sapisid),
            cookies["__Secure-1PAPISID"]?.let { hash("SAPISID1PHASH", it) },
            cookies["__Secure-3PAPISID"]?.let { hash("SAPISID3PHASH", it) },
        ).joinToString(" ")
    }

    private fun sha1(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}
