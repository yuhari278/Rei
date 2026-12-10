package app.tunebox.core.innertube

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The history page's shape (shelves by day under a single-column tab), filled with real song
 * rows from the saved playlist response: a signed-in history can't be saved as a fixture.
 */
class HistoryParserTest {
    private val rows: List<JsonElement> = run {
        val text = javaClass.classLoader!!.getResource("playlist.json")!!.readText()
        val playlist = Json.parseToJsonElement(text).jsonObject
        val shelf = playlist.path("contents", "twoColumnBrowseResultsRenderer", "secondaryContents", "sectionListRenderer", "contents", 0)
            .let { it.path("musicPlaylistShelfRenderer") ?: it.path("musicShelfRenderer") }
        shelf.path("contents")!!.jsonArray.filter { it.jsonObject.containsKey("musicResponsiveListItemRenderer") }
    }

    private fun shelf(title: String, items: List<JsonElement>) = buildJsonObject {
        put("musicShelfRenderer", buildJsonObject {
            put("title", buildJsonObject { put("runs", JsonArray(listOf(buildJsonObject { put("text", title) }))) })
            put("contents", JsonArray(items))
        })
    }

    private fun history(vararg shelves: JsonObject): JsonObject = Json.parseToJsonElement(
        """{"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":${JsonArray(shelves.toList())}}}}}]}}}""",
    ).jsonObject

    @Test
    fun readsSongsFromEveryDayNewestFirst() {
        assertTrue("fixture has rows", rows.size >= 3)
        val songs = BrowseParser.history(history(shelf("Today", rows.take(2)), shelf("Yesterday", rows.drop(2).take(1))))
        val expected = rows.take(3).map { SearchParser.songRow(it.jsonObject.getValue("musicResponsiveListItemRenderer").jsonObject)!!.id }
        assertEquals(expected, songs.map { it.id })
        assertTrue(songs.all { it.title.isNotBlank() && it.artists.isNotEmpty() })
    }

    @Test
    fun aSongPlayedOnTwoDaysIsListedOnce() {
        val songs = BrowseParser.history(history(shelf("Today", rows.take(1)), shelf("Last week", rows.take(2))))
        assertEquals(2, songs.size)
    }

    @Test
    fun signedOutHistoryIsEmpty() {
        assertEquals(emptyList<Any>(), BrowseParser.history(JsonObject(emptyMap())))
    }
}
