package app.tunebox.core.player

import org.junit.Assert.assertEquals
import org.junit.Test

class LoudnessTest {
    @Test
    fun loudSongsAreTurnedDownToTheTarget() {
        // 6 dB too loud: half the amplitude.
        assertEquals(0.501f, LoudnessStore.volumeFor(6f), 0.001f)
        assertEquals(0.1f, LoudnessStore.volumeFor(20f), 0.001f)
    }

    @Test
    fun quietOrUnknownSongsPlayAtFullVolume() {
        assertEquals(1f, LoudnessStore.volumeFor(-4f), 0f)
        assertEquals(1f, LoudnessStore.volumeFor(0f), 0f)
        assertEquals(1f, LoudnessStore.volumeFor(null), 0f)
    }

    @Test
    fun theCutIsCapped() {
        assertEquals(LoudnessStore.volumeFor(20f), LoudnessStore.volumeFor(45f), 0f)
    }
}
