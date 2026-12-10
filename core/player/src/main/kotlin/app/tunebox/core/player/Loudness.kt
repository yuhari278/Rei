package app.tunebox.core.player

import android.content.Context
import kotlin.math.pow

/**
 * Each song's loudness as YouTube measured it (dB above its -14 LUFS target), kept on the
 * phone: downloaded and cached songs play without asking YouTube, and still need it.
 */
class LoudnessStore(context: Context) {
    private val prefs = context.getSharedPreferences("loudness", Context.MODE_PRIVATE)

    /** Called with the song's video ID when its loudness becomes known. */
    @Volatile
    var onLearned: ((videoId: String) -> Unit)? = null

    fun get(videoId: String): Float? = if (prefs.contains(videoId)) prefs.getFloat(videoId, 0f) else null

    fun put(videoId: String, loudnessDb: Float) {
        if (get(videoId) == loudnessDb) return
        prefs.edit().putFloat(videoId, loudnessDb).apply()
        onLearned?.invoke(videoId)
    }

    companion object {
        /** Never turn a song down by more than this, whatever the measurement says. */
        private const val MAX_CUT_DB = 20f

        /**
         * The player volume (0..1) that brings a song [loudnessDb] above the target down to
         * it. Like YouTube Music, quieter songs are left as they are, never boosted.
         */
        fun volumeFor(loudnessDb: Float?): Float {
            if (loudnessDb == null || loudnessDb <= 0f) return 1f
            return 10f.pow(-loudnessDb.coerceAtMost(MAX_CUT_DB) / 20f)
        }
    }
}
