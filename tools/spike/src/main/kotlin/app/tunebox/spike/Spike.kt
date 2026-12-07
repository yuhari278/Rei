package app.tunebox.spike

import app.tunebox.core.innertube.InnerTubeClient
import app.tunebox.core.innertube.VisitorData
import app.tunebox.core.stream.NewPipeResolver
import app.tunebox.core.stream.PlayerClient
import app.tunebox.core.stream.ResolvedStream
import app.tunebox.core.stream.StreamResolver
import app.tunebox.core.stream.VisionOsHlsResolver
import app.tunebox.core.stream.VisionOsResolver
import app.tunebox.core.stream.YouTubePlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

private const val MIB = 1024L * 1024
private const val FIRST_BYTES = 2 * MIB
private const val SEEK_BYTES = 256 * 1024L

private data class Case(val label: String, val videoId: String)

/** One resolver on one song: whether it resolved, and whether the audio actually downloads. */
private data class Outcome(val resolve: String, val download: String, val ok: Boolean)

fun main(args: Array<String>) = runBlocking {
    val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
    val json = Json { ignoreUnknownKeys = true }
    val visitor = VisitorData(http)
    val player = YouTubePlayer(http, json, visitor::get)
    val innerTube = InnerTubeClient(http, json)

    println("Visitor ID: " + runCatching { visitor.get().take(12) + "…" }.getOrElse { "FAILED: ${it.message}" })

    val cases = if (args.isNotEmpty()) {
        args.map { Case("arg", it) }
    } else {
        buildList {
            for (query in listOf("Espresso Sabrina Carpenter", "Bohemian Rhapsody Queen")) {
                val id = runCatching { firstVideoId(innerTube.search(query)) }.getOrNull()
                if (id != null) add(Case("search: $query", id)) else println("Search failed for '$query'")
            }
            add(Case("music video", "dQw4w9WgXcQ"))
            add(Case("age-restricted", "HtVdAasjOgU"))
        }
    }

    val resolvers: List<StreamResolver> = listOf(
        VisionOsResolver(player),
        VisionOsHlsResolver(player),
        NewPipeResolver(http),
    )

    val rows = mutableListOf<List<String>>()
    for (case in cases) {
        for (resolver in resolvers) {
            val outcome = check(http, resolver, case.videoId)
            rows += listOf(case.label, case.videoId, resolver.name, outcome.resolve, outcome.download, if (outcome.ok) "PASS" else "FAIL")
            println("${if (outcome.ok) "PASS" else "FAIL"}  ${case.label} [${case.videoId}] via ${resolver.name}: ${outcome.resolve} | ${outcome.download}")
        }
    }

    println()
    printTable(listOf("Song", "ID", "Resolver", "Resolved", "Download", "Result"), rows)
}

private suspend fun check(http: OkHttpClient, resolver: StreamResolver, videoId: String): Outcome {
    val started = System.nanoTime()
    val stream = try {
        resolver.resolve(videoId)
    } catch (e: Exception) {
        return Outcome("error: ${e.message?.take(80)}", "-", ok = false)
    } ?: return Outcome("no stream", "-", ok = false)
    val resolveMs = (System.nanoTime() - started) / 1_000_000
    val summary = buildString {
        append(stream.mimeType)
        stream.bitrate?.let { append(", ${it / 1000} kbps") }
        stream.contentLength?.let { append(", %.1f MB".format(it / 1e6)) }
        append(", ${resolveMs} ms")
    }
    val ua = if (resolver.name.startsWith("visionOS")) PlayerClient.VISION_OS.userAgent else null
    return try {
        val download = if (stream.isHls) checkHls(http, stream, ua) else checkProgressive(http, stream, ua)
        Outcome(summary, download.first, download.second)
    } catch (e: Exception) {
        Outcome(summary, "error: ${e.message?.take(80)}", ok = false)
    }
}

/** The first 2 MiB (past the 1 MiB cut-off YouTube applies to unauthorised URLs), then a seek. */
private suspend fun checkProgressive(http: OkHttpClient, stream: ResolvedStream, ua: String?): Pair<String, Boolean> {
    val length = stream.contentLength
    val wantFirst = if (length != null) minOf(FIRST_BYTES, length) else FIRST_BYTES
    val first = rangeGet(http, stream.url, 0, wantFirst - 1, ua)
    val firstOk = first.bytes == wantFirst
    val seek = if (length != null && length > 2 * SEEK_BYTES) {
        rangeGet(http, stream.url, length / 2, length / 2 + SEEK_BYTES - 1, ua)
    } else {
        null
    }
    val seekOk = seek == null || seek.bytes == SEEK_BYTES
    val text = buildString {
        append("first ${first.bytes / 1024} KiB (HTTP ${first.code}, ${first.kibPerSec} KiB/s)")
        if (seek != null) append(", seek ${seek.bytes / 1024} KiB (HTTP ${seek.code})")
    }
    return text to (firstOk && seekOk)
}

private suspend fun checkHls(http: OkHttpClient, stream: ResolvedStream, ua: String?): Pair<String, Boolean> {
    val playlist = getText(http, stream.url, ua)
    val segments = VisionOsHlsResolver.segmentUrls(playlist)
    if (segments.isEmpty()) return "empty playlist" to false
    val first = rangeGet(http, segments.first(), null, null, ua)
    val middle = rangeGet(http, segments[segments.size / 2], null, null, ua)
    val ok = first.code == 200 && middle.code == 200 && first.bytes > 0 && middle.bytes > 0
    return "${segments.size} segments; first ${first.bytes / 1024} KiB (HTTP ${first.code}), middle ${middle.bytes / 1024} KiB (HTTP ${middle.code})" to ok
}

private class Got(val code: Int, val bytes: Long, val millis: Long) {
    val kibPerSec: Long get() = if (millis == 0L) 0 else bytes * 1000 / 1024 / millis
}

private suspend fun rangeGet(http: OkHttpClient, url: String, from: Long?, to: Long?, ua: String?): Got =
    withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).apply {
            if (ua != null) header("User-Agent", ua)
            if (from != null && to != null) header("Range", "bytes=$from-$to")
        }.build()
        val started = System.nanoTime()
        http.newCall(request).execute().use { r ->
            var total = 0L
            if (r.isSuccessful) {
                val source = r.body.source()
                val buffer = ByteArray(64 * 1024)
                val input = source.inputStream()
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                }
            }
            Got(r.code, total, (System.nanoTime() - started) / 1_000_000)
        }
    }

private suspend fun getText(http: OkHttpClient, url: String, ua: String?): String = withContext(Dispatchers.IO) {
    val request = Request.Builder().url(url).apply { if (ua != null) header("User-Agent", ua) }.build()
    http.newCall(request).execute().use { it.body.string() }
}

/** The first `videoId` anywhere in a search response: the top result. */
private fun firstVideoId(element: JsonElement): String? = when (element) {
    is JsonObject -> (element["videoId"] as? JsonPrimitive)?.content
        ?: element.values.firstNotNullOfOrNull { firstVideoId(it) }
    is JsonArray -> element.firstNotNullOfOrNull { firstVideoId(it) }
    else -> null
}

private fun printTable(header: List<String>, rows: List<List<String>>) {
    val all = listOf(header) + rows
    val widths = header.indices.map { col -> all.maxOf { it[col].length }.coerceAtMost(60) }
    fun line(cells: List<String>) = cells.mapIndexed { i, c -> c.take(60).padEnd(widths[i]) }.joinToString(" | ")
    println(line(header))
    println(widths.joinToString("-+-") { "-".repeat(it) })
    rows.forEach { println(line(it)) }
}
