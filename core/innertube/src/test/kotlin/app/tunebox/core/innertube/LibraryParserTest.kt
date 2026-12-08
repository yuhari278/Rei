package app.tunebox.core.innertube

import app.tunebox.core.model.CollectionKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Real signed-in responses (region MY), saved 2026-12-07. The account's name, handle,
 * photo and channel ID were replaced, and tracking fields removed.
 */
class LibraryParserTest {
    private fun fixture(name: String): JsonObject =
        Json.parseToJsonElement(javaClass.getResource("/$name")!!.readText()).jsonObject

    @Test
    fun parsesAccountMenu() {
        val account = AccountParser.accountMenu(fixture("account_menu.json"))
        assertNotNull(account)
        assertEquals("Test User", account!!.name)
        assertEquals("@testuser", account.handle)
        assertTrue(account.photoUrl!!.startsWith("https://yt3.ggpht.com/test-user-photo"))
    }

    @Test
    fun signedOutAccountMenuIsNull() {
        assertNull(AccountParser.accountMenu(fixture("home.json")))
    }

    @Test
    fun parsesLibraryPlaylistsSkippingNewPlaylistTile() {
        val page = BrowseParser.libraryGrid(fixture("library_playlists.json"))
        assertEquals(listOf(BrowseParser.LIKED_SONGS), page.cards.map { it.browseId })
        val liked = page.cards.single()
        assertEquals(CollectionKind.PLAYLIST, liked.kind)
        assertEquals("Liked Music", liked.title)
        assertNull(page.continuation)
        assertFalse(page.continuationIsCommand)
    }

    @Test
    fun emptyLibraryHasNoCards() {
        val page = BrowseParser.libraryGrid(fixture("library_albums_empty.json"))
        assertTrue(page.cards.isEmpty())
        assertNull(page.continuation)
    }
}
