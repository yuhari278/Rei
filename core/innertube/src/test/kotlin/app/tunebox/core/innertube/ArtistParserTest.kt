package app.tunebox.core.innertube

import app.tunebox.core.model.CollectionKind
import app.tunebox.core.model.HomeItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A real anonymous response (region MY), Tulus's artist page, saved 2026-12-08. Tracking fields removed. */
class ArtistParserTest {
    private val page = BrowseParser.artist(
        "UC_DHlXllTSMB8pTC38_leFg",
        Json.parseToJsonElement(javaClass.getResource("/artist.json")!!.readText()).jsonObject,
    )

    @Test
    fun parsesHeader() {
        assertEquals("Tulus", page.name)
        assertEquals("54M monthly audience", page.audience)
        assertNotNull(page.bannerUrl)
        val description = page.description!!
        assertTrue(description.startsWith("Muhammad Tulus"))
        assertFalse(description.contains("Wikipedia"))
        assertEquals("RDAOlR_mLBRwCJ4JLOuZV9JNWw", page.shuffle?.playlistId)
        assertEquals("RDEMlR_mLBRwCJ4JLOuZV9JNWw", page.mix?.playlistId)
    }

    @Test
    fun parsesTopSongs() {
        assertEquals(
            listOf("5F28ye50-Kc", "qrnJL6P-QqQ", "1RrF6Ee_io0", "-WF72CWKKEI", "aZLzcvHffVc"),
            page.topSongs.map { it.id },
        )
        val first = page.topSongs.first()
        assertEquals("Teh Hijau", first.title)
        assertEquals(listOf("Tulus"), first.artists.map { it.name })
        // The album is in the fourth column, after "267M plays".
        assertEquals("Teh Hijau", first.album?.title)
        assertEquals("VLOLAK5uy_mHgw7gB4UOePEByyIUPoXcCIWTbVade7w", page.topSongsBrowseId)
    }

    @Test
    fun parsesShelves() {
        assertEquals(
            listOf("Albums", "Singles & EPs", "Videos", "Live performances", "Featured on", "Playlists by Tulus", "Fans might also like"),
            page.shelves.map { it.title },
        )
        val albums = page.shelves.first().items.map { (it as HomeItem.CollectionItem).card }
        assertEquals("Manusia", albums.first().title)
        assertEquals(CollectionKind.ALBUM, albums.first().kind)

        val similar = page.shelves.last().items.map { (it as HomeItem.ArtistItem).artist }
        assertEquals(10, similar.size)
        assertEquals("UCYiSvu9_A7NtzaOmHzyg0JQ", similar.first().id)
        assertEquals("Monita Tahalea", similar.first().name)
        assertEquals("178K monthly audience", similar.first().subtitle)
    }
}
