package app.tunebox.core.player

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.util.concurrent.ConcurrentHashMap

/** Debug builds: how long each stream request takes to answer and to finish. */
@OptIn(UnstableApi::class)
internal class NetworkTimingLogger : TransferListener {
    private class Transfer(val started: Long) {
        var answered = 0L
        var bytes = 0L
    }

    private val transfers = ConcurrentHashMap<DataSource, Transfer>()

    override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
        transfers[source] = Transfer(System.nanoTime())
    }

    override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
        val t = transfers[source] ?: return
        t.answered = System.nanoTime()
        Log.d(TAG, "open @${dataSpec.position} len=${dataSpec.length}: first response in ${(t.answered - t.started) / 1_000_000} ms")
    }

    override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
        transfers[source]?.let { it.bytes += bytesTransferred }
    }

    override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
        val t = transfers.remove(source) ?: return
        val ms = (System.nanoTime() - t.started) / 1_000_000
        Log.d(TAG, "closed @${dataSpec.position}: ${t.bytes / 1024} KiB in $ms ms")
    }

    private companion object {
        const val TAG = "TuneboxNet"
    }
}
