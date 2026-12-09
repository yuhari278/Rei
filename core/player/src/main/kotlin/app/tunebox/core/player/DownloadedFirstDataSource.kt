package app.tunebox.core.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener

/**
 * Plays a song from [Downloads] when all of it is downloaded, else through [fallback]
 * (the song cache and the network). Decided per open: a half-downloaded song is a
 * different file than the one streamed, so the two never mix.
 */
@OptIn(UnstableApi::class)
internal class DownloadedFirstDataSource(
    private val downloads: Downloads,
    private val downloaded: DataSource,
    private val fallback: DataSource,
) : DataSource {
    private var current: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        downloaded.addTransferListener(transferListener)
        fallback.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val videoId = StreamUrlCache.videoIdOf(dataSpec.uri)
        val source = if (videoId != null && downloads.isDownloaded(videoId)) downloaded else fallback
        current = source
        return source.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = checkNotNull(current).read(buffer, offset, length)

    override fun getUri(): Uri? = current?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = current?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            current?.close()
        } finally {
            current = null
        }
    }

    class Factory(private val downloads: Downloads, private val fallback: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            DownloadedFirstDataSource(downloads, downloads.playbackSources.createDataSource(), fallback.createDataSource())
    }
}
