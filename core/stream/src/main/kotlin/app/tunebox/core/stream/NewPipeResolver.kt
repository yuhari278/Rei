package app.tunebox.core.stream

import app.tunebox.core.model.AudioQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo

/**
 * NewPipe Extractor, which keeps up with YouTube's signature and throttling challenges.
 * The fallback when the direct InnerTube clients stop working, like ytm-rs's yt-dlp path.
 */
class NewPipeResolver(http: OkHttpClient) : StreamResolver {
    override val name = "NewPipe"

    init {
        initOnce(http)
    }

    override suspend fun resolve(videoId: String, quality: AudioQuality): ResolvedStream? = withContext(Dispatchers.IO) {
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
        val streams = info.audioStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        // averageBitrate is in kbps.
        val best = when (quality) {
            AudioQuality.HIGH -> streams.maxByOrNull { it.averageBitrate }
            AudioQuality.NORMAL -> streams.minByOrNull { kotlin.math.abs(it.averageBitrate - 70) }
            AudioQuality.LOW -> streams.minByOrNull { it.averageBitrate }
        } ?: return@withContext null
        ResolvedStream(
            url = best.content,
            mimeType = best.format?.mimeType ?: "audio/*",
            bitrate = best.averageBitrate.takeIf { it > 0 }?.times(1000),
            contentLength = best.itagItem?.contentLength?.takeIf { it > 0 },
            expiresAtMillis = expiryOf(best.content),
        )
    }

    private class OkHttpDownloader(private val http: OkHttpClient) : Downloader() {
        override fun execute(request: Request): Response {
            val body = request.dataToSend()?.toRequestBody()
                ?: if (request.httpMethod() == "POST") ByteArray(0).toRequestBody() else null
            val builder = okhttp3.Request.Builder()
                .url(request.url())
                .method(request.httpMethod(), body)
                .header("User-Agent", USER_AGENT)
            request.headers().forEach { (name, values) ->
                builder.removeHeader(name)
                values.forEach { builder.addHeader(name, it) }
            }
            http.newCall(builder.build()).execute().use { r ->
                if (r.code == 429) throw ReCaptchaException("reCaptcha challenge requested", request.url())
                return Response(r.code, r.message, r.headers.toMultimap(), r.body.string(), r.request.url.toString())
            }
        }
    }

    private companion object {
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

        @Volatile
        var initialized = false

        @Synchronized
        fun initOnce(http: OkHttpClient) {
            if (initialized) return
            NewPipe.init(OkHttpDownloader(http))
            initialized = true
        }
    }
}
