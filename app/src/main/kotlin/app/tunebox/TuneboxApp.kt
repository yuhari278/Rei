package app.tunebox

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.widget.Toast
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.tunebox.feature.library.SaveToPlaylistDialog
import app.tunebox.feature.library.SongAccountViewModel
import org.koin.compose.viewmodel.koinViewModel
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.navArgument
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.tunebox.core.player.PlayerConnection
import app.tunebox.feature.artist.ArtistScreen
import app.tunebox.feature.artist.GridScreen
import app.tunebox.core.model.BrowseTarget
import app.tunebox.core.ui.LocalSongActions
import app.tunebox.core.ui.MiniPlayer
import app.tunebox.core.ui.SongActions
import app.tunebox.core.ui.R as UiR
import app.tunebox.feature.collection.CollectionScreen
import app.tunebox.feature.home.HomeScreen
import app.tunebox.feature.library.LibraryScreen
import app.tunebox.feature.nowplaying.NowPlayingScreen
import app.tunebox.feature.settings.LoginScreen
import app.tunebox.feature.settings.SettingsScreen
import app.tunebox.feature.search.SearchScreen

private enum class Tab(val route: String, val label: String, @DrawableRes val icon: Int) {
    Home("home", "Home", UiR.drawable.ic_home),
    Search("search", "Search", UiR.drawable.ic_search),
    Library("library", "Library", UiR.drawable.ic_library),
}

private const val SETTINGS_ROUTE = "settings"
private const val COLLECTION_ROUTE = "collection/{browseId}"
private const val LOGIN_ROUTE = "login"

private fun collectionRoute(browseId: String) = "collection/${Uri.encode(browseId)}"

private const val ARTIST_ROUTE = "artist/{browseId}"

private fun artistRoute(browseId: String) = "artist/${Uri.encode(browseId)}"

private const val GRID_ROUTE = "grid/{browseId}?params={params}&title={title}"

private fun gridRoute(target: BrowseTarget, title: String) =
    "grid/${Uri.encode(target.browseId)}?params=${Uri.encode(target.params.orEmpty())}&title=${Uri.encode(title)}"

/** A shelf's "More": a playlist (an artist's videos) opens as one, anything else as a grid of cards. */
private fun moreRoute(target: BrowseTarget, title: String) =
    if (target.browseId.startsWith("VL") || target.browseId.startsWith("MPRE")) collectionRoute(target.browseId) else gridRoute(target, title)

@Composable
fun TuneboxApp(player: PlayerConnection) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val playerState by player.state.collectAsStateWithLifecycle()
    var nowPlayingOpen by rememberSaveable { mutableStateOf(false) }
    // The tab the user is in, for pages that aren't tabs themselves.
    var lastTab by rememberSaveable { mutableStateOf(Tab.Home) }
    LaunchedEffect(backStack?.destination?.route) {
        Tab.entries.firstOrNull { it.route == backStack?.destination?.route }?.let { lastTab = it }
    }
    val showNowPlaying = nowPlayingOpen && playerState.hasMedia
    val account: SongAccountViewModel = koinViewModel()
    val signedIn by account.signedIn.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(account) {
        account.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    // The ⋮ menu on every song.
    val songActions = remember(player, navController, signedIn) {
        SongActions(
            startRadio = player::playRadio,
            playNext = player::playNext,
            addToQueue = player::addToQueue,
            openArtist = { id -> navController.navigate(artistRoute(id)) },
            openAlbum = { id -> navController.navigate(collectionRoute(id)) },
            saveToPlaylist = if (signedIn) account::openSave else null,
        )
    }
    account.saving.collectAsStateWithLifecycle().value?.let { saving ->
        SaveToPlaylistDialog(saving, onSave = account::save, onDismiss = account::dismissSave)
    }
    // Whether the song playing is liked, looked up while Now playing is open.
    val currentSongId = playerState.queue.getOrNull(playerState.currentIndex)?.songId
    LaunchedEffect(showNowPlaying, currentSongId, signedIn) {
        if (showNowPlaying && signedIn && currentSongId != null) account.loadLike(currentSongId)
    }
    val like by account.like.collectAsStateWithLifecycle()

    CompositionLocalProvider(LocalSongActions provides songActions) {
        Box {
            Scaffold(
                bottomBar = bottomBar@{
                    // Google's sign-in page gets the whole screen: tapping away mid-sign-in would abandon it.
                    if (backStack?.destination?.route == LOGIN_ROUTE) return@bottomBar
                    Column {
                        if (playerState.hasMedia) {
                            MiniPlayer(
                                title = playerState.title ?: "Unknown",
                                artist = playerState.artist,
                                isPlaying = playerState.isPlaying,
                                onTogglePlay = player::togglePlayPause,
                                artworkUrl = playerState.artworkUrl,
                                isLoading = playerState.isLoading,
                                error = playerState.error,
                                onClick = { nowPlayingOpen = true },
                            )
                        }
                        NavigationBar {
                            val route = backStack?.destination?.route
                            Tab.entries.forEach { tab ->
                                // Pages opened from a tab (settings, albums, sign-in) keep that tab highlighted.
                                val selected = if (Tab.entries.any { it.route == route }) route == tab.route else tab == lastTab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(tab.route) {
                                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                                    label = { Text(tab.label) },
                                )
                            }
                        }
                    }
                },
            ) { padding ->
                NavHost(
                    navController = navController,
                    startDestination = Tab.Home.route,
                    // Consumed, so a screen's imePadding() only adds what the keyboard covers beyond the bars.
                    modifier = Modifier.padding(padding).consumeWindowInsets(padding),
                ) {
                    composable(Tab.Home.route) {
                        HomeScreen(
                            onOpenSettings = { navController.navigate(SETTINGS_ROUTE) },
                            // One song from a shelf: play it, then songs like it.
                            onPlay = { songs, index -> player.playRadio(songs[index]) },
                            onOpenCollection = { card -> navController.navigate(collectionRoute(card.browseId)) },
                            onOpenArtist = { artist -> navController.navigate(artistRoute(artist.id)) },
                        )
                    }
                    composable(
                        ARTIST_ROUTE,
                        arguments = listOf(navArgument("browseId") { type = NavType.StringType }),
                    ) { entry ->
                        ArtistScreen(
                            browseId = entry.arguments?.getString("browseId").orEmpty(),
                            onBack = { navController.popBackStack() },
                            onPlay = { songs, index -> player.play(songs, index, shuffle = false) },
                            onPlayRadio = player::playRadio,
                            onOpenCollection = { id -> navController.navigate(collectionRoute(id)) },
                            onOpenArtist = { id -> navController.navigate(artistRoute(id)) },
                            onOpenMore = { target, title -> navController.navigate(moreRoute(target, title)) },
                        )
                    }
                    composable(
                        GRID_ROUTE,
                        arguments = listOf(
                            navArgument("browseId") { type = NavType.StringType },
                            navArgument("params") { type = NavType.StringType; defaultValue = "" },
                            navArgument("title") { type = NavType.StringType; defaultValue = "" },
                        ),
                    ) { entry ->
                        val args = entry.arguments
                        GridScreen(
                            target = BrowseTarget(
                                args?.getString("browseId").orEmpty(),
                                args?.getString("params")?.ifEmpty { null },
                            ),
                            title = args?.getString("title").orEmpty(),
                            onBack = { navController.popBackStack() },
                            onPlayRadio = player::playRadio,
                            onOpenCollection = { id -> navController.navigate(collectionRoute(id)) },
                            onOpenArtist = { id -> navController.navigate(artistRoute(id)) },
                        )
                    }
                    composable(
                        COLLECTION_ROUTE,
                        arguments = listOf(navArgument("browseId") { type = NavType.StringType }),
                    ) { entry ->
                        CollectionScreen(
                            browseId = entry.arguments?.getString("browseId").orEmpty(),
                            onBack = { navController.popBackStack() },
                            onPlay = player::play,
                            onOpenArtist = { id -> navController.navigate(artistRoute(id)) },
                        )
                    }
                    composable(Tab.Search.route) {
                        SearchScreen(
                            onPlay = { songs, index -> player.playRadio(songs[index]) },
                            onOpenArtist = { id -> navController.navigate(artistRoute(id)) },
                        )
                    }
                    composable(Tab.Library.route) {
                        LibraryScreen(
                            onSignIn = { navController.navigate(LOGIN_ROUTE) },
                            onOpenCollection = { browseId -> navController.navigate(collectionRoute(browseId)) },
                        )
                    }
                    composable(SETTINGS_ROUTE) {
                        SettingsScreen(
                            onBack = { navController.popBackStack() },
                            onSignIn = { navController.navigate(LOGIN_ROUTE) },
                        )
                    }
                    composable(LOGIN_ROUTE) { LoginScreen(onClose = { navController.popBackStack() }) }
                }
            }

            AnimatedVisibility(
                visible = showNowPlaying,
                enter = slideInVertically { it },
                exit = slideOutVertically { it },
            ) {
                // Registered while the screen is up, so it's after (and wins over) the NavHost's.
                BackHandler { nowPlayingOpen = false }
                NowPlayingScreen(
                    player = player,
                    liked = like?.takeIf { signedIn && it.videoId == currentSongId }?.liked,
                    onToggleLike = account::toggleLike,
                    onCollapse = { nowPlayingOpen = false },
                    onOpenArtist = { id ->
                        nowPlayingOpen = false
                        navController.navigate(artistRoute(id))
                    },
                )
            }
        }
    }
}
