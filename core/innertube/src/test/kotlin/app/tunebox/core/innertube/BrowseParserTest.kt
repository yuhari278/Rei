package app.tunebox.core.innertube

import app.tunebox.core.model.CollectionKind
import app.tunebox.core.model.HomeItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Real responses (anonymous, region MY), saved 2026-12-07. */
class BrowseParserTest {
    private fun fixture(name: String): JsonObject =
        Json.parseToJsonElement(javaClass.getResource("/$name")!!.readText()).jsonObject

    @Test
    fun parsesHomeShelves() {
        val home = BrowseParser.home(fixture("home.json"))
        assertEquals(listOf("Song mixes", "New releases"), home.shelves.map { it.title })
        assertNotNull(home.continuation)

        val songs = home.shelves[0].items
        assertEquals(20, songs.size)
        val first = (songs.first() as HomeItem.SongItem).song
        assertEquals("5F28ye50-Kc", first.id)
        assertEquals("Teh Hijau", first.title)

        val releases = home.shelves[1].items.map { (it as HomeItem.CollectionItem).card }
        assertEquals(10, releases.size)
        assertEquals(9, releases.count { it.kind == CollectionKind.ALBUM })
        val album = releases.first { it.kind == CollectionKind.ALBUM }
        assertTrue(album.browseId.startsWith("MPREb_"))
        assertTrue(album.subtitle.isNotBlank())
        assertNotNull(album.thumbnailUrl)
    }

    @Test
    fun parsesHomeContinuation() {
        val more = BrowseParser.homeContinuation(fixture("home_continuation.json"))
        assertEquals(listOf("Trending songs for you", "This year in music", "Indian Music"), more.shelves.map { it.title })
        val playlist = (more.shelves[1].items.first() as HomeItem.CollectionItem).card
        assertEquals(CollectionKind.PLAYLIST, playlist.kind)
        assertEquals("Pop Hits 2026", playlist.title)
        assertTrue(playlist.browseId.startsWith("VL"))
    }

    @Test
    fun parsesAlbumPage() {
        val album = BrowseParser.collection("MPREb_RLKXd4ez03w", fixture("album.json"))
        assertEquals(CollectionKind.ALBUM, album.kind)
        assertEquals("Interval Bang (From \"Jailer 2\")", album.title)
        assertEquals("Single • 2026", album.subtitle)
        assertEquals("1 song • 3 minutes, 31 seconds", album.info)
        assertEquals(listOf("Anirudh Ravichander"), album.artists.map { it.name })

        val song = album.songs.single()
        assertEquals("P7O_u2dsnoc", song.id)
        assertEquals(211_000L, song.durationMs)
        // Album rows have no artist, artwork or album of their own; they come from the header.
        assertEquals(listOf("Anirudh Ravichander"), song.artists.map { it.name })
        assertEquals(album.thumbnailUrl, song.thumbnailUrl)
        assertEquals("MPREb_RLKXd4ez03w", song.album?.id)
        assertNull(album.continuation)
    }

    @Test
    fun parsesPlaylistPage() {
        val playlist = BrowseParser.collection("VLRDCLAK5uy_mtKQttdFDfL4DPBvYpUhevav962eQbmgM", fixture("playlist.json"))
        assertEquals(CollectionKind.PLAYLIST, playlist.kind)
        assertEquals("Pop Hits 2026", playlist.title)
        assertEquals("50 songs • 2 hours, 58 minutes", playlist.info)
        assertEquals(50, playlist.songs.size)

        val first = playlist.songs.first()
        assertEquals("oIv_Y2RPQ_A", first.id)
        assertEquals("Man I Need", first.title)
        assertEquals(listOf("Olivia Dean"), first.artists.map { it.name })
        assertEquals(202_000L, first.durationMs)
        assertNotNull(first.thumbnailUrl)
        // All 50 songs came in the first page.
        assertNull(playlist.continuation)
    }
}
