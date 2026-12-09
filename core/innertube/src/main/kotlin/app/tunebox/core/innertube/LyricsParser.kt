package app.tunebox.core.innertube

import app.tunebox.core.model.LyricLine
import app.tunebox.core.model.Lyrics
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/** Lyrics from LRCLIB (synced, in LRC format) and from YouTube Music (plain). */
object LyricsParser {
    private val TIMESTAMP = Regex("""\[(\d{1,3}):(\d{1,2}(?:[.:]\d{1,3})?)]""")

    /**
     * LRC text (`[01:23.45]A line`) as timed lines, in time order. A line can carry several
     * times (a repeated chorus); tags like `[ar:Artist]` are skipped. Empty if nothing is timed.
     */
    fun parseLrc(lrc: String): List<LyricLine> = lrc.lineSequence().flatMap { raw ->
        val line = raw.trim()
        var rest = line
        val times = mutableListOf<Long>()
        while (true) {
            val match = TIMESTAMP.matchAt(rest, 0) ?: break
            val minutes = match.groupValues[1].toLong()
            val seconds = match.groupValues[2].replace(':', '.').toDouble()
            times += minutes * 60_000 + (seconds * 1000).toLong()
            rest = rest.substring(match.range.last + 1)
        }
        times.asSequence().map { LyricLine(rest.trim(), it) }
    }.sortedBy { it.startMs }.toList()

    /** Plain text as lines (kept blank between verses). */
    fun plainLines(text: String): List<LyricLine> = text.trim().lines().map { LyricLine(it.trim()) }

    /**
     * One LRCLIB track (`/api/get`, or an item of `/api/search`): its synced lyrics if it
     * has them, else its plain ones when [allowPlain]. Null when there are none, or for
     * instrumentals.
     */
    fun lrcLib(track: JsonElement?, allowPlain: Boolean = true): Lyrics? {
        val obj = track as? JsonObject ?: return null
        if ((obj["instrumental"] as? JsonPrimitive)?.booleanOrNull == true) return null
        obj.path("syncedLyrics").string()?.let(::parseLrc)?.takeIf { it.isNotEmpty() }?.let {
            return Lyrics(it, LRCLIB)
        }
        if (!allowPlain) return null
        return obj.path("plainLyrics").string()?.takeIf { it.isNotBlank() }?.let { Lyrics(plainLines(it), LRCLIB) }
    }

    /** An LRCLIB track's length in seconds. */
    fun lrcLibDuration(track: JsonElement?): Double? = (track.path("duration") as? JsonPrimitive)?.doubleOrNull

    /** The browse ID (`MPLY…`) of a song's lyrics, from its watch page (`next`); null if it has none. */
    fun lyricsBrowseId(next: JsonElement?): String? = findFirst(next) { key, value ->
        key == "browseId" && value.string()?.startsWith("MPLY") == true
    }?.string()

    /** YouTube Music's lyrics page (`browse` of `MPLY…`): plain lyrics and their credit. */
    fun youTube(browse: JsonElement?): Lyrics? {
        val shelf = findFirst(browse) { key, _ -> key == "musicDescriptionShelfRenderer" } ?: return null
        val text = shelf.path("description").runsText().takeIf { it.isNotBlank() } ?: return null
        val credit = shelf.path("footer").runsText().trim().ifBlank { "YouTube Music" }
        return Lyrics(plainLines(text), credit)
    }

    /** The first value, depth first, whose key matches. */
    private fun findFirst(element: JsonElement?, match: (String, JsonElement) -> Boolean): JsonElement? = when (element) {
        is JsonObject -> element.entries.firstNotNullOfOrNull { (key, value) ->
            if (match(key, value)) value else findFirst(value, match)
        }
        is JsonArray -> element.firstNotNullOfOrNull { findFirst(it, match) }
        else -> null
    }

    const val LRCLIB = "LRCLIB"
}
