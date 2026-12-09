package app.tunebox.core.innertube

import app.tunebox.core.model.LyricLine
import kotlinx.serialization.json.Json
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

class LyricsParserTest {
    @Test
    fun lrcLinesAreTimedAndInOrder() {
        val lines = LyricsParser.parseLrc(
            """
            [ar:Someone]
            [00:12.50]First line
            [01:02.05][00:30.00]Chorus
            [00:20.123]
            """.trimIndent(),
        )
        assertEquals(
            listOf(
                LyricLine("First line", 12_500),
                LyricLine("", 20_123),
                LyricLine("Chorus", 30_000),
                LyricLine("Chorus", 62_050),
            ),
            lines,
        )
    }

    @Test
    fun textWithoutTimesIsNotLrc() {
        assertTrue(LyricsParser.parseLrc("Just words\nMore words").isEmpty())
    }

    @Test
    fun lrcLibPrefersSyncedAndSkipsInstrumentals() {
        val synced = Json.parseToJsonElement("""{"plainLyrics":"a\nb","syncedLyrics":"[00:01.00]a\n[00:02.00]b"}""")
        val lyrics = LyricsParser.lrcLib(synced)!!
        assertTrue(lyrics.synced)
        assertEquals(2, lyrics.lines.size)

        val plainOnly = Json.parseToJsonElement("""{"plainLyrics":"a\n\nb","syncedLyrics":null}""")
        assertEquals(listOf("a", "", "b"), LyricsParser.lrcLib(plainOnly)!!.lines.map { it.text })
        assertNull(LyricsParser.lrcLib(plainOnly, allowPlain = false))

        assertNull(LyricsParser.lrcLib(Json.parseToJsonElement("""{"instrumental":true,"plainLyrics":"x"}""")))
    }

    @Test
    fun youTubeLyricsComeFromTheDescriptionShelf() {
        val next = Json.parseToJsonElement(
            """{"tabs":[{"tabRenderer":{"endpoint":{"browseEndpoint":{"browseId":"MPTRt_x"}}}},
               {"tabRenderer":{"endpoint":{"browseEndpoint":{"browseId":"MPLYt_abc"}}}}]}""",
        )
        assertEquals("MPLYt_abc", LyricsParser.lyricsBrowseId(next))

        val browse = Json.parseToJsonElement(
            """{"contents":{"sectionListRenderer":{"contents":[{"musicDescriptionShelfRenderer":{
               "description":{"runs":[{"text":"Line one\nLine two"}]},
               "footer":{"runs":[{"text":"Source: LyricFind"}]}}}]}}}""",
        )
        val lyrics = LyricsParser.youTube(browse)!!
        assertEquals(listOf("Line one", "Line two"), lyrics.lines.map { it.text })
        assertEquals("Source: LyricFind", lyrics.source)
    }
}
