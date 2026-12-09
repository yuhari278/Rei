package app.tunebox.core.player

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Player
import app.tunebox.core.data.MusicRepository
import app.tunebox.core.model.RadioPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Keeps the queue going with similar songs, like YouTube Music's radio and autoplay.
 *
 * - [start]: replace what comes after the current song with that song's radio.
 * - [topUp], on every queue change: when a radio is running and few songs are left, add
 *   its next page; when the queue is on its last song and [autoplay] is on, start a radio
 *   of that last song after it.
 *
 * Runs on the player's (main) thread.
 */
internal class Radio(
    private val repository: MusicRepository,
    private val scope: CoroutineScope,
) {
    var autoplay = true

    private var job: Job? = null
    private var continuation: String? = null
    private var pausedUntil = 0L

    /** Forget the running radio: the queue was replaced. */
    fun reset() {
        job?.cancel()
        job = null
        continuation = null
        pausedUntil = 0L
    }

    fun start(player: Player, seedId: String) {
        reset()
        // Radio order matters; shuffling it would also mix the seed's history back in.
        player.shuffleModeEnabled = false
        load(player, seedId, replaceUpcoming = true) { repository.radio(seedId) }
    }

    fun topUp(player: Player) {
        if (job?.isActive == true || player.mediaItemCount == 0) return
        // Repeat plays the queue again instead.
        if (player.repeatMode != Player.REPEAT_MODE_OFF) return
        if (SystemClock.elapsedRealtime() < pausedUntil) return
        val upcoming = upcomingCount(player, MORE_WHEN_LEFT + 1)
        val token = continuation
        when {
            token != null && upcoming <= MORE_WHEN_LEFT ->
                load(player, anchorId = null, replaceUpcoming = false) { repository.radioMore(token) }
            token == null && autoplay && upcoming == 0 -> {
                val timeline = player.currentTimeline
                val last = timeline.getLastWindowIndex(player.shuffleModeEnabled)
                if (last == C.INDEX_UNSET) return
                val seedId = player.getMediaItemAt(last).mediaId
                load(player, anchorId = null, replaceUpcoming = false) { repository.radio(seedId) }
            }
        }
    }

    /**
     * Fetch a page and add its songs that aren't queued yet. With [replaceUpcoming], the
     * songs after the current one are dropped first, but only if [anchorId] is still playing.
     */
    private fun load(player: Player, anchorId: String?, replaceUpcoming: Boolean, fetch: suspend () -> RadioPage) {
        job = scope.launch {
            val page = try {
                fetch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.i(TAG, "Radio not loaded: ${e.javaClass.simpleName} ${e.message}")
                pausedUntil = SystemClock.elapsedRealtime() + RETRY_AFTER_MS
                return@launch
            }
            if (anchorId != null && player.currentMediaItem?.mediaId != anchorId) return@launch
            if (replaceUpcoming) {
                val after = player.currentMediaItemIndex + 1
                if (after < player.mediaItemCount) player.removeMediaItems(after, player.mediaItemCount)
            }
            val queued = HashSet<String>().apply {
                for (i in 0 until player.mediaItemCount) add(player.getMediaItemAt(i).mediaId)
            }
            val fresh = page.songs.filter { it.id !in queued }
            player.addMediaItems(fresh.map { it.toMediaItem(fromRadio = true) })
            continuation = page.continuation
            // Nothing new (a radio that keeps repeating itself): don't ask again right away.
            if (fresh.isEmpty()) pausedUntil = SystemClock.elapsedRealtime() + RETRY_AFTER_MS
        }
    }

    /** Songs after the current one in play order, counting up to [limit]. */
    private fun upcomingCount(player: Player, limit: Int): Int {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return 0
        var index = player.currentMediaItemIndex
        var count = 0
        while (count < limit) {
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (index == C.INDEX_UNSET) break
            count++
        }
        return count
    }

    private companion object {
        const val TAG = "Tunebox"

        /** Add a radio's next page when this many songs are left (at least the most songs downloaded ahead). */
        const val MORE_WHEN_LEFT = 5
        const val RETRY_AFTER_MS = 30_000L
    }
}
