package app.tunebox.core.player

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.util.Log
import app.tunebox.core.data.EqualizerSettings

/** What the phone's equalizer offers, for the equalizer page. */
data class EqualizerInfo(
    /** Each band's centre, in Hz. */
    val bandFrequencies: List<Int>,
    /** The lowest and highest band level, in millibels. */
    val minLevel: Int,
    val maxLevel: Int,
    /** The phone's own presets, by name, with their band levels. */
    val presets: List<Pair<String, List<Int>>>,
    val hasBassBoost: Boolean,
) {
    companion object {
        /**
         * What the phone offers, once read. Some phones (this OPPO among them) allow one
         * equalizer at a time, so while the player holds its own, a second one to read from
         * can't be made: the player's tells this what it offers instead.
         */
        @Volatile
        private var known: EqualizerInfo? = null

        /**
         * Read the phone's equalizer, on an audio session of its own (nothing needs to be
         * playing), unless already known. Null if the phone has none.
         */
        fun probe(context: Context): EqualizerInfo? {
            known?.let { return it }
            val session = context.getSystemService(AudioManager::class.java).generateAudioSessionId()
            var eq: Equalizer? = null
            var bass: BassBoost? = null
            return try {
                eq = Equalizer(0, session)
                val hasBass = try {
                    bass = BassBoost(0, session)
                    bass.strengthSupported
                } catch (e: Exception) {
                    false
                }
                read(eq, hasBass)
            } catch (e: Exception) {
                Log.w("Tunebox", "no equalizer: ${e.message}")
                // The player may have made its own in the meantime.
                known
            } finally {
                eq?.release()
                bass?.release()
            }
        }

        /**
         * Note what [eq] offers. Goes through its presets, so only for one that's off (as
         * it is when just made): on, the sound would jump through them.
         */
        internal fun learn(eq: Equalizer, hasBass: Boolean) {
            if (known != null) return
            try {
                read(eq, hasBass)
            } catch (e: Exception) {
                Log.w("Tunebox", "equalizer not read: ${e.message}")
            }
        }

        private fun read(eq: Equalizer, hasBass: Boolean): EqualizerInfo {
            val bands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val presets = (0 until eq.numberOfPresets).map { i ->
                eq.usePreset(i.toShort())
                eq.getPresetName(i.toShort()) to (0 until bands).map { b -> eq.getBandLevel(b.toShort()).toInt() }
            }
            return EqualizerInfo(
                bandFrequencies = (0 until bands).map { eq.getCenterFreq(it.toShort()) / 1000 },
                minLevel = range[0].toInt(),
                maxLevel = range[1].toInt(),
                presets = presets,
                hasBassBoost = hasBass,
            ).also { known = it }
        }
    }
}

/**
 * The equalizer and bass boost on the player's audio session, set from [EqualizerSettings].
 * Also tells the phone's own sound settings (Dolby and the like) that music is playing, so
 * they can apply too.
 */
internal class AudioEffects(private val context: Context) {
    private var session = 0
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var settings = EqualizerSettings()

    /** Attach to the player's audio [sessionId]; again when it changes. */
    fun attach(sessionId: Int) {
        if (sessionId == session || sessionId == 0) return
        release()
        session = sessionId
        equalizer = try {
            Equalizer(0, sessionId)
        } catch (e: Exception) {
            Log.w("Tunebox", "equalizer unavailable: ${e.message}")
            null
        }
        bassBoost = try {
            BassBoost(0, sessionId).takeIf { it.strengthSupported }
        } catch (e: Exception) {
            null
        }
        // Read while still off; apply() then sets the saved levels.
        equalizer?.let { EqualizerInfo.learn(it, bassBoost != null) }
        context.sendBroadcast(sessionIntent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION))
        apply(settings)
    }

    fun apply(settings: EqualizerSettings) {
        this.settings = settings
        equalizer?.run {
            try {
                val bands = numberOfBands.toInt()
                val (low, high) = bandLevelRange.let { it[0] to it[1] }
                // Saved for another phone (a different number of bands): play it flat.
                val levels = settings.bandLevels.takeIf { it.size == bands } ?: List(bands) { 0 }
                levels.forEachIndexed { band, level -> setBandLevel(band.toShort(), level.toShort().coerceIn(low, high)) }
                enabled = settings.enabled
            } catch (e: Exception) {
                Log.w("Tunebox", "equalizer not set: ${e.message}")
            }
        }
        bassBoost?.run {
            try {
                setStrength(settings.bassBoost.coerceIn(0, 1000).toShort())
                enabled = settings.enabled && settings.bassBoost > 0
            } catch (e: Exception) {
                Log.w("Tunebox", "bass boost not set: ${e.message}")
            }
        }
    }

    fun release() {
        if (session != 0) context.sendBroadcast(sessionIntent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION))
        equalizer?.release()
        bassBoost?.release()
        equalizer = null
        bassBoost = null
        session = 0
    }

    private fun sessionIntent(action: String) = Intent(action)
        .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, session)
        .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
        .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
}
