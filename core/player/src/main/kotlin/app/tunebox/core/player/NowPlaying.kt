package app.tunebox.core.player

import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What's playing, kept up to date by [PlaybackService] for the home-screen widgets. */
class NowPlaying {
    data class Info(
        val hasMedia: Boolean = false,
        val title: String? = null,
        val artist: String? = null,
        /** Small (a few hundred pixels), as widgets can only carry so much. */
        val artwork: Bitmap? = null,
        val isPlaying: Boolean = false,
    )

    private val _info = MutableStateFlow(Info())
    val info: StateFlow<Info> = _info.asStateFlow()

    internal fun update(info: Info) {
        _info.value = info
    }
}
