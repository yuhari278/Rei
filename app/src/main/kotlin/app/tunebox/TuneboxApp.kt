package app.tunebox

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.navArgument
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.tunebox.core.player.PlayerConnection
import app.tunebox.core.ui.MiniPlayer
import app.tunebox.core.ui.R as UiR
import app.tunebox.feature.collection.CollectionScreen
import app.tunebox.feature.home.HomeScreen
import app.tunebox.feature.library.LibraryScreen
import app.tunebox.feature.nowplaying.NowPlayingScreen
import app.tunebox.feature.settings.SettingsScreen
import app.tunebox.feature.search.SearchScreen

private enum class Tab(val route: String, val label: String, @DrawableRes val icon: Int) {
    Home("home", "Home", UiR.drawable.ic_home),
    Search("search", "Search", UiR.drawable.ic_search),
    Library("library", "Library", UiR.drawable.ic_library),
}

private const val SETTINGS_ROUTE = "settings"
private const val COLLECTION_ROUTE = "collection/{browseId}"

private fun collectionRoute(browseId: String) = "collection/${Uri.encode(browseId)}"

@Composable
fun TuneboxApp(player: PlayerConnection) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val playerState by player.state.collectAsStateWithLifecycle()
    var nowPlayingOpen by rememberSaveable { mutableStateOf(false) }
    val showNowPlaying = nowPlayingOpen && playerState.hasMedia

    Box {
        Scaffold(
            bottomBar = {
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
                        Tab.entries.forEach { tab ->
                            val route = backStack?.destination?.route
                            // Settings and album/playlist pages open from Home, so Home stays highlighted.
                            val selected = backStack?.destination?.hierarchy?.any { it.route == tab.route } == true ||
                                (tab == Tab.Home && (route == SETTINGS_ROUTE || route == COLLECTION_ROUTE))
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
                modifier = Modifier.padding(padding),
            ) {
                composable(Tab.Home.route) {
                    HomeScreen(
                        onOpenSettings = { navController.navigate(SETTINGS_ROUTE) },
                        onPlay = { songs, index -> player.play(songs, index) },
                        onOpenCollection = { card -> navController.navigate(collectionRoute(card.browseId)) },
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
                    )
                }
                composable(Tab.Search.route) { SearchScreen(onPlay = player::play) }
                composable(Tab.Library.route) { LibraryScreen() }
                composable(SETTINGS_ROUTE) { SettingsScreen(onBack = { navController.popBackStack() }) }
            }
        }

        AnimatedVisibility(
            visible = showNowPlaying,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            // Registered while the screen is up, so it's after (and wins over) the NavHost's.
            BackHandler { nowPlayingOpen = false }
            NowPlayingScreen(player = player, onCollapse = { nowPlayingOpen = false })
        }
    }
}
