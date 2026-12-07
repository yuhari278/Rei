package app.tunebox.core.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection

/**
 * Lets the player buffer the rest of the song that's playing, plus [lookaheadUs] of the
 * next one for a gapless transition, and no further. Later songs are downloaded by
 * [Prebufferer] into the disk cache instead, which follows the user's settings (how many,
 * Wi-Fi only, off) and doesn't hold them in memory.
 */
@OptIn(UnstableApi::class)
internal class CurrentSongLoadControl(
    private val delegate: LoadControl,
    private val lookaheadUs: Long = 5_000_000L,
) : LoadControl {
    private val period = Timeline.Period()

    // Every method is forwarded by hand: LoadControl's methods are Java defaults, which
    // Kotlin's `by delegate` doesn't forward (the deprecated fallbacks then throw).
    override fun onPrepared(playerId: PlayerId) = delegate.onPrepared(playerId)

    override fun onTracksSelected(
        parameters: LoadControl.Parameters,
        trackGroups: TrackGroupArray,
        trackSelections: Array<out ExoTrackSelection?>,
    ) = delegate.onTracksSelected(parameters, trackGroups, trackSelections)

    override fun onStopped(playerId: PlayerId) = delegate.onStopped(playerId)

    override fun onReleased(playerId: PlayerId) = delegate.onReleased(playerId)

    override fun getAllocator(playerId: PlayerId) = delegate.getAllocator(playerId)

    override fun getBackBufferDurationUs(playerId: PlayerId) = delegate.getBackBufferDurationUs(playerId)

    override fun retainBackBufferFromKeyframe(playerId: PlayerId) = delegate.retainBackBufferFromKeyframe(playerId)

    override fun shouldStartPlayback(parameters: LoadControl.Parameters) = delegate.shouldStartPlayback(parameters)

    override fun shouldContinuePreloading(
        playerId: PlayerId,
        timeline: Timeline,
        mediaPeriodId: MediaSource.MediaPeriodId,
        bufferedDurationUs: Long,
    ) = delegate.shouldContinuePreloading(playerId, timeline, mediaPeriodId, bufferedDurationUs)

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        val timeline = parameters.timeline
        val periodUid = parameters.mediaPeriodId.periodUid
        if (!timeline.isEmpty && timeline.getIndexOfPeriod(periodUid) != C.INDEX_UNSET) {
            val durationUs = timeline.getPeriodByUid(periodUid, period).durationUs
            if (durationUs != C.TIME_UNSET) {
                val remainingUs = durationUs - parameters.playbackPositionUs
                if (parameters.bufferedDurationUs >= remainingUs + lookaheadUs) return false
            }
        }
        return delegate.shouldContinueLoading(parameters)
    }
}
