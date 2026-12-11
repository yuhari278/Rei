package app.tunebox.core.player

import app.tunebox.core.model.HomeShelf
import app.tunebox.core.model.quickPicksFirst
import org.junit.Assert.assertEquals
import org.junit.Test

/** Car Home and the phone's Home put shelves in the same order. */
class HomeOrderTest {
    private fun shelf(title: String, style: HomeShelf.Style = HomeShelf.Style.NORMAL) =
        HomeShelf(title, emptyList(), style = style)

    @Test
    fun quickPicksThenSongMixesThenYouTubesOrder() {
        val youtube = listOf(
            shelf("Albums for you"),
            shelf("Song mixes"),
            shelf("Long listens"),
            shelf("Quick picks", HomeShelf.Style.QUICK_PICKS),
            shelf("From the community"),
        )
        assertEquals(
            listOf("Quick picks", "Song mixes", "Albums for you", "Long listens", "From the community"),
            youtube.quickPicksFirst().map { it.title },
        )
    }

    @Test
    fun withoutQuickPicksOrSongMixesNothingMoves() {
        val youtube = listOf(shelf("Albums for you"), shelf("Long listens"), shelf("Covers"))
        assertEquals(youtube, youtube.quickPicksFirst())
    }
}
