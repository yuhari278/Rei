package app.tunebox

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.tunebox.core.player.PlayerConnection
import app.tunebox.core.ui.MiniPlayer
import app.tunebox.core.ui.R as UiR
import app.tunebox.feature.home.HomeScreen
import app.tunebox.feature.library.LibraryScreen
import app.tunebox.feature.search.SearchScreen

private enum class Tab(val route: String, val label: String, @DrawableRes val icon: Int) {
    Home("home", "Home", UiR.drawable.ic_home),
    Search("search", "Search", UiR.drawable.ic_search),
    Library("library", "Library", UiR.drawable.ic_library),
}

@Composable
fun TuneboxApp(player: PlayerConnection) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val playerState by player.state.collectAsStateWithLifecycle()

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
                    )
                }
                NavigationBar {
                    Tab.entries.forEach { tab ->
                        val selected = backStack?.destination?.hierarchy?.any { it.route == tab.route } == true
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
            composable(Tab.Home.route) { HomeScreen() }
            composable(Tab.Search.route) { SearchScreen(onPlay = player::play) }
            composable(Tab.Library.route) { LibraryScreen() }
        }
    }
}
