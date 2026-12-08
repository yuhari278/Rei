package app.tunebox.core.innertube

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Real anonymous responses (region MY), radio of "Teh Hijau", saved 2026-12-08. Tracking fields removed. */
class WatchParserTest {
    private fun fixture(name: String): JsonObject =
        Json.parseToJsonElement(javaClass.getResource("/$name")!!.readText()).jsonObject

    @Test
    fun parsesRadio() {
        val radio = WatchParser.radio(fixture("radio.json"))
        assertEquals(50, radio.songs.size)
        assertNotNull(radio.continuation)
        // The seed song comes first.
        assertEquals("5F28ye50-Kc", radio.songs[0].id)

        val second = radio.songs[1]
        assertEquals("qrnJL6P-QqQ", second.id)
        assertEquals("Jatuh Suka", second.title)
        assertEquals(listOf("Tulus"), second.artists.map { it.name })
        assertEquals("UC_DHlXllTSMB8pTC38_leFg", second.artists[0].id)
        assertEquals("MPREb_7FNmIeIV9kf", second.album?.id)
        assertEquals("Manusia", second.album?.title)
        assertEquals(235_000L, second.durationMs)
        assertNotNull(second.thumbnailUrl)
    }

    @Test
    fun keepsEveryArtistOfACollaboration() {
        val song = WatchParser.radio(fixture("radio.json")).songs.single { it.id == "Z1FyY4sM7ok" }
        assertEquals(listOf("Naykilla", "Tenxi", "Jemsii"), song.artists.map { it.name })
        assertEquals("Kasih Aba Aba", song.album?.title)
    }

    @Test
    fun parsesRadioContinuation() {
        val more = WatchParser.radio(fixture("radio_continuation.json"))
        assertEquals(49, more.songs.size)
        assertNotNull(more.continuation)

        // A video: channel, views and likes instead of an album.
        val video = more.songs.single { it.id == "gaUpesrgDkk" }
        assertEquals(listOf("Shabarimuhammad"), video.artists.map { it.name })
        assertNull(video.album)
        assertEquals(195_000L, video.durationMs)
    }
}
