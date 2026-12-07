package app.tunebox.core.innertube

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchParserTest {
    // A real "Bohemian Rhapsody" songs search, saved 2026-12-07.
    private val response = Json.parseToJsonElement(
        javaClass.getResource("/search_songs.json")!!.readText(),
    ).jsonObject

    @Test
    fun parsesSongRows() {
        val songs = SearchParser.songs(response)
        assertEquals(20, songs.size)

        val first = songs.first()
        assertEquals("BSTsnWoslP4", first.id)
        assertEquals("Bohemian Rhapsody", first.title)
        assertEquals(listOf("Queen"), first.artists.map { it.name })
        assertEquals("UCEPMVbUzImPl4p8k4LkGevA", first.artists.single().id)
        assertEquals("A Night At The Opera", first.album?.title)
        assertEquals(355_000L, first.durationMs)
        assertTrue(first.thumbnailUrl!!.contains("=w120-h120"))
    }

    @Test
    fun everyRowHasIdTitleAndArtist() {
        SearchParser.songs(response).forEach { song ->
            assertEquals(11, song.id.length)
            assertTrue(song.title.isNotBlank())
            assertTrue("no artist for ${song.title}", song.artists.isNotEmpty())
        }
    }

    @Test
    fun durations() {
        assertEquals(202_000L, SearchParser.parseDuration("3:22"))
        assertEquals(3_723_000L, SearchParser.parseDuration("1:02:03"))
        assertNull(SearchParser.parseDuration("1.2M plays"))
        assertNull(SearchParser.parseDuration("•"))
    }

    @Test
    fun resizesThumbnails() {
        assertEquals("https://x/a=w544-h544-l90-rj", resizedThumbnail("https://x/a=w60-h60-l90-rj", 544))
    }

    // Real suggestions while typing "minami", saved 2026-12-07.
    private val suggestionsResponse = Json.parseToJsonElement(
        javaClass.getResource("/search_suggestions.json")!!.readText(),
    ).jsonObject

    @Test
    fun parsesSearchSuggestions() {
        val suggestions = SearchParser.suggestions(suggestionsResponse)
        assertEquals("minami", suggestions.queries.first())
        assertEquals(6, suggestions.queries.size)

        // The artist row isn't playable and is left out; songs and videos stay.
        assertEquals(
            listOf("gxp3R7l1iSk", "TFALdg7HUJU", "0YF8vecQWYs", "2lwj7fcWL4Q"),
            suggestions.songs.map { it.id },
        )
        val first = suggestions.songs.first()
        assertEquals("Kawakiwoameku", first.title)
        assertEquals(listOf("minami"), first.artists.map { it.name })
    }
}
