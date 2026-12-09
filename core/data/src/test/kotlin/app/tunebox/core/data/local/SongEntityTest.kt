package app.tunebox.core.data.local

import app.tunebox.core.model.AlbumRef
import app.tunebox.core.model.ArtistRef
import app.tunebox.core.model.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class SongEntityTest {
    @Test
    fun songSurvivesTheDatabase() {
        val song = Song(
            id = "abc",
            title = "Title",
            artists = listOf(ArtistRef("UC1", "First"), ArtistRef(null, "Unlinked, with comma")),
            album = AlbumRef("MPREb_1", "Album"),
            durationMs = 123_000,
            thumbnailUrl = "https://example.invalid/a.jpg",
        )
        val converters = Converters()
        val entity = SongEntity.of(song)
        val stored = entity.copy(artists = converters.artistsFromJson(converters.artistsToJson(entity.artists)))
        assertEquals(song, stored.toSong())
    }

    @Test
    fun songWithoutAlbumOrDuration() {
        val song = Song(id = "x", title = "T", artists = emptyList())
        assertEquals(song, SongEntity.of(song).toSong())
    }
}
