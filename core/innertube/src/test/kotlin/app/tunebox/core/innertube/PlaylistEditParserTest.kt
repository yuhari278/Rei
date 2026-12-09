package app.tunebox.core.innertube

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Signed-in responses, trimmed to the parts the parser reads (shapes as ytmusicapi documents them). */
class PlaylistEditParserTest {
    private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    @Test
    fun parsesPlaylistOptions() {
        // Trimmed from a real response (2026-12-09); IDs and titles made up.
        val options = PlaylistEditParser.playlistOptions(
            json(
                """{"contents":[{"addToPlaylistRenderer":{"playlists":[
                  {"playlistAddToOptionRenderer":{"playlistId":"LM","title":{"runs":[{"text":"Liked Music"}]},
                    "shortBylineText":{"simpleText":"709 songs"},
                    "thumbnailRenderer":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"https://www.gstatic.com/liked.png"}]}}}}},
                  {"playlistAddToOptionRenderer":{"playlistId":"PLaaa","title":{"runs":[{"text":"Road trip"}]},
                    "shortBylineText":{"runs":[{"text":"14"},{"text":" tracks"}]},
                    "thumbnailRenderer":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[
                      {"url":"https://yt3.googleusercontent.com/x=w44-h44","width":44,"height":44},
                      {"url":"https://yt3.googleusercontent.com/x=w88-h88","width":88,"height":88}]}}}}},
                  {"somethingElse":{}}
                ]}}]}""",
            ),
        )
        assertEquals(listOf("Liked Music", "Road trip"), options.map { it.title })
        assertEquals(PlaylistEditParser.LIKED_MUSIC, options[0].playlistId)
        assertEquals("709 songs", options[0].subtitle)
        assertEquals("14 tracks", options[1].subtitle)
        assertEquals("https://yt3.googleusercontent.com/x=w88-h88", options[1].thumbnailUrl)
    }

    @Test
    fun readsEditResults() {
        assertEquals(PlaylistEditParser.EditResult.Done, PlaylistEditParser.editResult(json("""{"status":"STATUS_SUCCEEDED"}""")))
        // A song that's already there, with DEDUPE_OPTION_CHECK (real response, trimmed).
        val duplicate = json(
            """{"status":"STATUS_FAILED","actions":[{"addToToastAction":{"item":{"notificationActionRenderer":{
              "responseText":{"runs":[{"text":"This track is already in the playlist"}]}}}}}]}""",
        )
        assertEquals(
            PlaylistEditParser.EditResult.Refused("This track is already in the playlist"),
            PlaylistEditParser.editResult(duplicate),
        )
        assertEquals(PlaylistEditParser.EditResult.Refused(null), PlaylistEditParser.editResult(json("{}")))
    }

    @Test
    fun readsLikeStatus() {
        fun next(status: String) = json(
            """{"playerOverlays":{"playerOverlayRenderer":{"actions":[{"likeButtonRenderer":{"likeStatus":"$status"}}]}}}""",
        )
        assertEquals(true, PlaylistEditParser.likeStatus(next("LIKE")))
        assertEquals(false, PlaylistEditParser.likeStatus(next("INDIFFERENT")))
        assertNull(PlaylistEditParser.likeStatus(json("{}")))
        // The real anonymous radio response says INDIFFERENT.
        val radio = json(javaClass.getResource("/radio.json")!!.readText())
        assertEquals(false, PlaylistEditParser.likeStatus(radio))
    }

    @Test
    fun ownPlaylistIsEditableAndKeepsEntryIds() {
        val page = BrowseParser.collection(
            "VLPLmine",
            json(
                """{"contents":{"twoColumnBrowseResultsRenderer":{
                  "tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
                    {"musicEditablePlaylistDetailHeaderRenderer":{"header":{"musicResponsiveHeaderRenderer":{"title":{"runs":[{"text":"Mine"}]}}}}}
                  ]}}}}],
                  "secondaryContents":{"sectionListRenderer":{"contents":[{"musicPlaylistShelfRenderer":{"contents":[
                    {"musicResponsiveListItemRenderer":{
                      "flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Song A"}]}}}],
                      "playlistItemData":{"videoId":"vidA","playlistSetVideoId":"SETA"}}}
                  ]}}]}}
                }}}""",
            ),
        )
        assertEquals("Mine", page.title)
        assertTrue(page.editable)
        assertEquals("SETA", page.songs.single().setVideoId)
    }
}
