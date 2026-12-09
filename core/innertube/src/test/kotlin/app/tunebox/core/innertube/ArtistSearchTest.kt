package app.tunebox.core.innertube

import app.tunebox.core.model.CollectionKind
import app.tunebox.core.model.HomeItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Real anonymous responses (region MY), saved 2026-12-09. Tracking fields removed. */
class ArtistSearchTest {
    private fun load(name: String): JsonObject =
        Json.parseToJsonElement(javaClass.getResource("/$name")!!.readText()).jsonObject

    @Test
    fun parsesArtistSearch() {
        val artists = SearchParser.artists(load("search_artists.json"))
        val tulus = artists.first()
        assertEquals("UC_DHlXllTSMB8pTC38_leFg", tulus.id)
        assertEquals("Tulus", tulus.name)
        // "Artist • " is dropped: every row here is an artist.
        assertEquals("51.5M monthly audience", tulus.subtitle)
        assertTrue(tulus.thumbnailUrl!!.startsWith("https://"))
        assertTrue(artists.all { it.id.startsWith("UC") })
    }

    @Test
    fun suggestionsIncludeArtists() {
        val suggestions = SearchParser.suggestions(load("search_suggestions_artist.json"))
        assertEquals(listOf("Minami"), suggestions.artists.map { it.name })
        assertEquals("2.56M monthly audience", suggestions.artists.single().subtitle)
        assertEquals(3, suggestions.songs.size)
    }

    @Test
    fun artistShelvesLinkToTheirFullPage() {
        val page = BrowseParser.artist("UC_DHlXllTSMB8pTC38_leFg", load("artist.json"))
        val singles = page.shelves.first { it.title == "Singles & EPs" }
        assertEquals("MPADUC_DHlXllTSMB8pTC38_leFg", singles.more?.browseId)
        assertEquals("ggMIegYIAhoCAQI%3D", singles.more?.params)
    }

    @Test
    fun parsesDiscographyGrid() {
        val grid = BrowseParser.grid(load("artist_singles.json"))
        assertEquals("Tulus", grid.title)
        assertEquals(12, grid.items.size)
        val first = (grid.items.first() as HomeItem.CollectionItem).card
        assertEquals("Teh Hijau", first.title)
        assertEquals(CollectionKind.ALBUM, first.kind)
        assertEquals("Single • 2026", first.subtitle)
    }
}
