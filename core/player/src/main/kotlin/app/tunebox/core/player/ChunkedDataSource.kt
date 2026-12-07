package app.tunebox.core.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener

/**
 * Reads a stream as a series of range requests of [chunkBytes] each.
 *
 * googlevideo sends an open-ended request at only about twice the audio's bitrate
 * (~30 KB/s, so a song takes minutes to load), but answers each bounded range at full
 * speed (MB/s). ytm-rs's streamer works around this the same way.
 */
@OptIn(UnstableApi::class)
class ChunkedDataSource(
    private val upstream: DataSource,
    private val chunkBytes: Long = DEFAULT_CHUNK_BYTES,
) : DataSource {
    private var spec: DataSpec? = null
    private var position = 0L

    /** Absolute end of what to read (exclusive), or [UNSET] if not known. */
    private var end = UNSET
    private var chunkRemaining = 0L
    private var upstreamOpen = false

    override fun addTransferListener(transferListener: TransferListener) =
        upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        position = dataSpec.position
        end = if (dataSpec.length == UNSET) UNSET else dataSpec.position + dataSpec.length
        val requested = openChunk()
        if (end == UNSET) {
            val total = totalLength(upstream.responseHeaders)
            end = when {
                total != null -> total
                // The server ignored the range and is sending everything: read it to the end.
                requested != UNSET -> position + requested.also { chunkRemaining = it }
                else -> UNSET.also { chunkRemaining = Long.MAX_VALUE }
            }
        }
        return if (end == UNSET) UNSET else end - dataSpec.position
    }

    private fun openChunk(): Long {
        val spec = checkNotNull(spec)
        val length = if (end == UNSET) chunkBytes else minOf(chunkBytes, end - position)
        val opened = upstream.open(spec.subrange(position - spec.position, length))
        upstreamOpen = true
        chunkRemaining = if (opened == UNSET) length else opened
        return opened
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (end != UNSET && position >= end) return C.RESULT_END_OF_INPUT
        if (chunkRemaining == 0L) {
            upstream.close()
            upstreamOpen = false
            openChunk()
        }
        val read = upstream.read(buffer, offset, minOf(length.toLong(), chunkRemaining).toInt())
        if (read == C.RESULT_END_OF_INPUT) return C.RESULT_END_OF_INPUT
        position += read
        chunkRemaining -= read
        return read
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        spec = null
        if (upstreamOpen) {
            upstreamOpen = false
            upstream.close()
        }
    }

    class Factory(
        private val upstream: DataSource.Factory,
        private val chunkBytes: Long = DEFAULT_CHUNK_BYTES,
    ) : DataSource.Factory {
        override fun createDataSource() = ChunkedDataSource(upstream.createDataSource(), chunkBytes)
    }

    companion object {
        const val DEFAULT_CHUNK_BYTES = 2L * 1024 * 1024
        private const val UNSET = C.LENGTH_UNSET.toLong()

        /** The total size from a `Content-Range: bytes 0-2097151/5712345` header. */
        internal fun totalLength(headers: Map<String, List<String>>): Long? {
            val value = headers.entries.firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
                ?.value?.firstOrNull() ?: return null
            return value.substringAfterLast('/', "").trim().toLongOrNull()
        }
    }
}
