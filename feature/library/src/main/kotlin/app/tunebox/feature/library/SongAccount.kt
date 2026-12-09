package app.tunebox.feature.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tunebox.core.data.AccountRepository
import app.tunebox.core.data.MusicRepository
import app.tunebox.core.model.AccountEditFailed
import app.tunebox.core.model.PlaylistOption
import app.tunebox.core.model.Song
import app.tunebox.core.ui.Artwork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Liking the song playing and saving songs to your playlists. */
class SongAccountViewModel(
    private val repository: MusicRepository,
    accounts: AccountRepository,
) : ViewModel() {
    val signedIn: StateFlow<Boolean> = accounts.account.map { it != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** The like state of a song: its ID, and whether it's liked (null while loading). */
    data class Like(val videoId: String, val liked: Boolean?)

    private val _like = MutableStateFlow<Like?>(null)
    val like: StateFlow<Like?> = _like.asStateFlow()

    /** "Save to playlist" for [song]; [options] is null while loading. */
    data class Saving(val song: Song, val options: List<PlaylistOption>? = null, val error: String? = null)

    private val _saving = MutableStateFlow<Saving?>(null)
    val saving: StateFlow<Saving?> = _saving.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)

    /** One-off results to show as toasts. */
    val messages: Flow<String> = _messages.receiveAsFlow()

    /** Look up whether [videoId] is liked, unless it's already known. */
    fun loadLike(videoId: String) {
        if (_like.value?.videoId == videoId) return
        _like.value = Like(videoId, null)
        viewModelScope.launch {
            // Unknown (failed, or signed out): forget it, so the next look tries again.
            val liked = attempt { repository.isLiked(videoId) }
            _like.update { if (it?.videoId == videoId) liked?.let { l -> Like(videoId, l) } else it }
        }
    }

    fun toggleLike() {
        val current = _like.value ?: return
        val liked = current.liked ?: return
        _like.value = current.copy(liked = !liked)
        viewModelScope.launch {
            val done = attempt { repository.setLiked(current.videoId, !liked) } != null
            if (done) {
                _messages.trySend(if (liked) "Removed from Liked songs" else "Added to Liked songs")
            } else {
                // Put it back as it was.
                _like.update { if (it?.videoId == current.videoId) current else it }
                _messages.trySend("Couldn't change the like")
            }
        }
    }

    fun openSave(song: Song) {
        _saving.value = Saving(song)
        viewModelScope.launch {
            try {
                val options = repository.playlistOptions(song.id)
                _saving.update { if (it?.song == song) it.copy(options = options) else it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _saving.update { if (it?.song == song) it.copy(error = e.message ?: "Couldn't load your playlists") else it }
            }
        }
    }

    fun save(option: PlaylistOption) {
        val song = _saving.value?.song ?: return
        _saving.value = null
        viewModelScope.launch {
            val message = try {
                repository.addToPlaylist(option.playlistId, song.id)
                "Saved to ${option.title}"
            } catch (e: CancellationException) {
                throw e
            } catch (e: AccountEditFailed) {
                // YouTube's own words, like "This track is already in the playlist".
                e.message ?: "Couldn't save to ${option.title}"
            } catch (e: Exception) {
                "Couldn't save to ${option.title}"
            }
            _messages.trySend(message)
        }
    }

    fun dismissSave() {
        _saving.value = null
    }

    /** Null on failure; callers say what failed. */
    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

/** Your playlists to save a song to, with their covers. */
@Composable
fun SaveToPlaylistDialog(
    saving: SongAccountViewModel.Saving,
    onSave: (PlaylistOption) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save to playlist") },
        text = {
            val options = saving.options
            when {
                saving.error != null -> Text(saving.error)
                options == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                options.isEmpty() -> Text("You don't have any playlists yet. Make one in YouTube Music.")
                else -> LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(options, key = { it.playlistId }) { option ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onSave(option) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Artwork(url = option.thumbnailUrl, size = 48.dp)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(
                                    option.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (option.subtitle.isNotBlank()) {
                                    Text(
                                        option.subtitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
