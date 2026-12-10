package app.tunebox.core.player

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * When to stop playing: set from Now Playing, carried out by [PlaybackService], so it runs
 * on with the app closed. One per app, like [NowPlaying].
 */
class SleepTimer {
    sealed interface State {
        data object Off : State

        /** Fade out and pause at [endsAt] ([SystemClock.elapsedRealtime] time). */
        data class At(val endsAt: Long) : State {
            fun remainingMs(now: Long = SystemClock.elapsedRealtime()) = (endsAt - now).coerceAtLeast(0L)
        }

        /** Pause when the song playing now ends. */
        data object EndOfSong : State
    }

    private val _state = MutableStateFlow<State>(State.Off)
    val state: StateFlow<State> = _state.asStateFlow()

    fun stopIn(minutes: Int) {
        _state.value = State.At(SystemClock.elapsedRealtime() + minutes * 60_000L)
    }

    fun stopAtEndOfSong() {
        _state.value = State.EndOfSong
    }

    fun cancel() {
        _state.value = State.Off
    }
}
