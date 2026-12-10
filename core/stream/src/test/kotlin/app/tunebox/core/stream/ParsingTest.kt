package app.tunebox.core.stream

import app.tunebox.core.model.AudioQuality
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ParsingTest {
    private fun format(itag: Int, mime: String, url: String?) = Json.parseToJsonElement(
        """{"itag":$itag,"mimeType":"$mime; codecs=\"x\"","averageBitrate":130000,"contentLength":"4000000"
           ${if (url != null) ""","url":"$url"""" else ""}}""",
    ).jsonObject

    @Test
    fun prefersOpusThenAac() {
        val formats = listOf(
            format(140, "audio/mp4", "https://a/140?expire=1700000000&x=1"),
            format(251, "audio/webm", "https://a/251?expire=1700000000"),
            format(137, "video/mp4", "https://v/137"),
        )
        val stream = VisionOsResolver.pickAudio(formats)!!
        assertEquals("https://a/251?expire=1700000000", stream.url)
        assertEquals("audio/webm", stream.mimeType)
        assertEquals(4_000_000L, stream.contentLength)
        assertEquals(1_700_000_000_000L, stream.expiresAtMillis)
    }

    @Test
    fun picksTheFormatForEachQuality() {
        val all = listOf(251, 250, 249, 140, 139).map { format(it, "audio/webm", "https://a/$it") }
        assertEquals("https://a/251", VisionOsResolver.pickAudio(all, AudioQuality.HIGH)?.url)
        assertEquals("https://a/250", VisionOsResolver.pickAudio(all, AudioQuality.NORMAL)?.url)
        assertEquals("https://a/249", VisionOsResolver.pickAudio(all, AudioQuality.LOW)?.url)
        // Only AAC: low falls back to 139, normal and high to 140.
        val aac = listOf(140, 139).map { format(it, "audio/mp4", "https://a/$it") }
        assertEquals("https://a/139", VisionOsResolver.pickAudio(aac, AudioQuality.LOW)?.url)
        assertEquals("https://a/140", VisionOsResolver.pickAudio(aac, AudioQuality.NORMAL)?.url)
    }

    @Test
    fun skipsFormatsWithoutPlainUrl() {
        // A ciphered format has signatureCipher instead of url.
        val formats = listOf(format(251, "audio/webm", null), format(140, "audio/mp4", "https://a/140"))
        assertEquals("https://a/140", VisionOsResolver.pickAudio(formats)?.url)
        assertNull(VisionOsResolver.pickAudio(listOf(format(137, "video/mp4", "https://v"))))
    }

    @Test
    fun findsHlsAudioRenditionAndSegments() {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:URI="https://m/itag/233/index.m3u8",TYPE=AUDIO,GROUP-ID="233",NAME="Default"
            #EXT-X-MEDIA:URI="https://m/itag/234/index.m3u8",TYPE=AUDIO,GROUP-ID="234",NAME="Default",DEFAULT=YES
            #EXT-X-STREAM-INF:BANDWIDTH=149344,CODECS="avc1.4D400C,mp4a.40.2",AUDIO="234"
            https://m/video.m3u8
        """.trimIndent()
        assertEquals("https://m/itag/234/index.m3u8", VisionOsHlsResolver.audioPlaylistUrl(master, "234"))
        assertNull(VisionOsHlsResolver.audioPlaylistUrl(master, "140"))

        val media = "#EXTM3U\n#EXTINF:7.0,\nhttps://s/0\n#EXTINF:5.0,\nhttps://s/1\n#EXT-X-ENDLIST\n"
        assertEquals(listOf("https://s/0", "https://s/1"), VisionOsHlsResolver.segmentUrls(media))
    }

    @Test
    fun readsLoudness() {
        val loud = Json.parseToJsonElement("""{"itag":251,"mimeType":"audio/webm","url":"https://a/251","loudnessDb":6.39}""").jsonObject
        assertEquals(6.39f, VisionOsResolver.pickAudio(listOf(loud))!!.loudnessDb!!, 0.001f)
        assertNull(VisionOsResolver.pickAudio(listOf(format(251, "audio/webm", "https://a/251")))!!.loudnessDb)
    }
}
