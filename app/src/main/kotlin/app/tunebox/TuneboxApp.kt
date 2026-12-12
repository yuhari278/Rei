package app.tunebox

import app.tunebox.feature.settings.EqualizerScreen
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import app.tunebox.core.ui.LocalBottomBarPadding
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.annotation.DrawableRes
import app.tunebox.feature.nowplaying.ARTWORK_CORNER
import app.tunebox.core.innertube.resizedThumbnail
import app.tunebox.core.ui.BIG_COVER_PX
import coil3.imageLoader
import coil3.request.ImageRequest
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.widget.Toast
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.tunebox.feature.library.OfflineHome
import app.tunebox.feature.library.HistoryScreen
import app.tunebox.feature.library.SaveToPlaylistDialog
import app.tunebox.core.player.Downloads
import app.tunebox.core.ui.LocalDownloadStates
import org.koin.compose.koinInject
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
import app.tunebox.core.data.MusicRepository
import app.tunebox.core.data.Settings
import app.tunebox.core.model.MiniPlayerStyle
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
private const val EQUALIZER_ROUTE = "equalizer"

private fun collectionRoute(browseId: String) = "collection/${Uri.encode(browseId)}"

private const val ARTIST_ROUTE = "artist/{browseId}"

private fun artistRoute(browseId: String) = "artist/${Uri.encode(browseId)}"

private const val HISTORY_ROUTE = "history"

private const val GRID_ROUTE = "grid/{browseId}?params={params}&title={title}"

private fun gridRoute(target: BrowseTarget, title: String) =
    "grid/${Uri.encode(target.browseId)}?params=${Uri.encode(target.params.orEmpty())}&title=${Uri.encode(title)}"

/** A shelf's "More": a playlist (an artist's videos) opens as one, anything else as a grid of cards. */
private fun moreRoute(target: BrowseTarget, title: String) =
    if (target.browseId.startsWith("VL") || target.browseId.startsWith("MPRE")) collectionRoute(target.browseId) else gridRoute(target, title)

@Composable
fun TuneboxApp(player: PlayerConnection, openPlayerRequest: Int = 0) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val playerState by player.state.collectAsStateWithLifecycle()
    val sheet = rememberPlayerSheet()
    // The notification or a widget was tapped: show Now Playing over whatever page is open.
    LaunchedEffect(openPlayerRequest) {
        if (openPlayerRequest > 0) sheet.open()
    }
    // Fetch the song's big cover as it starts, so Now Playing opens with it sharp.
    val coverContext = LocalContext.current
    LaunchedEffect(playerState.artworkUrl) {
        val url = playerState.artworkUrl ?: return@LaunchedEffect
        coverContext.imageLoader.enqueue(ImageRequest.Builder(coverContext).data(resizedThumbnail(url, BIG_COVER_PX)).build())
    }
    // Nothing to play any more: nothing to show.
    LaunchedEffect(playerState.hasMedia) {
        if (!playerState.hasMedia) sheet.snapClosed()
    }
    // Lyrics stay open from song to song, and when the player is closed and opened again.
    var lyricsOpen by rememberSaveable { mutableStateOf(false) }
    // The tab the user is in, for pages that aren't tabs themselves.
    var lastTab by rememberSaveable { mutableStateOf(Tab.Home) }
    LaunchedEffect(backStack?.destination?.route) {
        Tab.entries.firstOrNull { it.route == backStack?.destination?.route }?.let { lastTab = it }
    }
    val account: SongAccountViewModel = koinViewModel()
    val signedIn by account.signedIn.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(account) {
        account.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    val downloads: Downloads = koinInject()
    val settings: Settings = koinInject()
    val repository: MusicRepository = koinInject()
    val miniPlayerStyle by settings.miniPlayerStyle.collectAsStateWithLifecycle(MiniPlayerStyle.PILLS)
    val downloadStates by downloads.states.collectAsStateWithLifecycle()
    val online by rememberOnline()
    // The ⋮ menu on every song.
    val songActions = remember(player, navController, signedIn) {
        SongActions(
            startRadio = player::playRadio,
            playNext = player::playNext,
            addToQueue = player::addToQueue,
            openArtist = { id -> navController.navigate(artistRoute(id)) },
            openAlbum = { id -> navController.navigate(collectionRoute(id)) },
            saveToPlaylist = if (signedIn) account::openSave else null,
            download = { downloads.download(listOf(it)) },
            removeDownload = { downloads.remove(listOf(it.id)) },
        )
    }
    account.saving.collectAsStateWithLifecycle().value?.let { saving ->
        SaveToPlaylistDialog(saving, onSave = account::save, onDismiss = account::dismissSave)
    }
    // Whether the song playing is liked, looked up while Now playing is open.
    val currentSongId = playerState.queue.getOrNull(playerState.currentIndex)?.songId
    // Watched rather than read, so opening the player doesn't redraw the whole app.
    LaunchedEffect(currentSongId, signedIn) {
        snapshotFlow { sheet.isOpen }.collect { open ->
            if (open && signedIn && currentSongId != null) account.loadLike(currentSongId)
        }
    }
    val like by account.like.collectAsStateWithLifecycle()

    CompositionLocalProvider(LocalSongActions provides songActions, LocalDownloadStates provides downloadStates) {
        Box {
            Scaffold(Modifier.hiddenUnderSheet(sheet)) { padding ->
                // Google's sign-in page gets the whole screen: tapping away mid-sign-in would abandon it.
                val showBars = backStack?.destination?.route != LOGIN_ROUTE
                // The mini player and tab bar float over the pages, which scroll on behind them;
                // pages end their lists with this much room so nothing stays hidden.
                var barsHeight by remember { mutableStateOf(0.dp) }
                val density = LocalDensity.current
                Box(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalBottomBarPadding provides if (showBars) barsHeight else 0.dp) {
                        NavHost(
                            navController = navController,
                            startDestination = Tab.Home.route,
                            enterTransition = { pageEnter(initialState.destination.route, targetState.destination.route, pop = false) },
                            exitTransition = { pageExit(initialState.destination.route, targetState.destination.route, pop = false) },
                            popEnterTransition = { pageEnter(initialState.destination.route, targetState.destination.route, pop = true) },
                            popExitTransition = { pageExit(initialState.destination.route, targetState.destination.route, pop = true) },
                            // Consumed, so a screen's imePadding() only adds what the keyboard covers beyond the bars.
                            modifier = Modifier
                                .padding(if (showBars) PaddingValues(top = padding.calculateTopPadding()) else padding)
                                .consumeWindowInsets(padding),
                        ) {
                            composable(Tab.Home.route) {
                                // Offline, Home is your downloads: everything else needs the network.
                                if (!online) {
                                    OfflineHome(onPlay = player::play)
                                    return@composable
                                }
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
                                    onDownload = { page -> downloads.download(page) },
                                    onRemoveDownloads = { page -> downloads.removeCollection(page.browseId, page.songs.map { it.id }) },
                            onAllDownloaded = downloads::adopt,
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
                                    onOpenHistory = { navController.navigate(HISTORY_ROUTE) },
                                    onPlay = player::play,
                                )
                            }
                            composable(HISTORY_ROUTE) {
                                HistoryScreen(onBack = { navController.popBackStack() }, onPlay = player::playRadio)
                            }
                            composable(SETTINGS_ROUTE) {
                                SettingsScreen(
                                    onBack = { navController.popBackStack() },
                                    onSignIn = { navController.navigate(LOGIN_ROUTE) },
                                    onOpenEqualizer = { navController.navigate(EQUALIZER_ROUTE) },
                                )
                            }
                            composable(EQUALIZER_ROUTE) { EqualizerScreen(onBack = { navController.popBackStack() }) }
                            composable(LOGIN_ROUTE) { LoginScreen(onClose = { navController.popBackStack() }) }
                        }
                    }
                    if (showBars) {
                        val route = backStack?.destination?.route
                        // Pages opened from a tab (settings, albums, sign-in) keep that tab highlighted.
                        val selectedTab = Tab.entries.firstOrNull { it.route == route } ?: lastTab
                        val tabs = Tab.entries.map { tab ->
                            TabItem(tab.label, tab.icon, selected = tab == selectedTab) {
                                // The tab you're in: back to its own page (from Settings, an
                                // album, an artist...), rather than restoring where you were.
                                if (tab == selectedTab && navController.popBackStack(tab.route, inclusive = false)) {
                                    return@TabItem
                                }
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        }
                        val nowPlaying = if (!playerState.hasMedia) null else NowPlayingBar(
                            title = playerState.title ?: "Unknown",
                            artist = playerState.artist,
                            artworkUrl = playerState.artworkUrl,
                            isPlaying = playerState.isPlaying,
                            isLoading = playerState.isLoading,
                            error = playerState.error,
                            onTogglePlay = player::togglePlayPause,
                            onOpen = { sheet.open() },
                            hasNext = playerState.hasNext,
                            onNext = player::next,
                            hasPrevious = playerState.hasPrevious,
                            onPrevious = player::previousSong,
                            progress = {
                                val duration = player.state.value.durationMs
                                if (duration == null || duration <= 0) 0f
                                else (player.positionMs().toFloat() / duration).coerceIn(0f, 1f)
                            },
                            placeModifier = Modifier.sheetOrigin(sheet),
                            artworkModifier = Modifier.sheetOriginArt(sheet),
                            onDrag = sheet::drag,
                            onDragEnd = sheet::settle,
                        )
                        val (barCorner, artCorner) = sheetCorners(miniPlayerStyle)
                        LaunchedEffect(barCorner, artCorner, density) {
                            sheet.originCorner = with(density) { barCorner.toPx() }
                            sheet.originArtCorner = with(density) { artCorner.toPx() }
                        }
                        BottomBars(
                            style = miniPlayerStyle,
                            tabs = tabs,
                            nowPlaying = nowPlaying,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .onSizeChanged { barsHeight = with(density) { it.height.toDp() } },
                        )
                    }
                }
            }

            // Kept built while a song is loaded (just not laid out or drawn while closed), so
            // opening it doesn't have to build the whole screen in the animation's first frame.
            if (playerState.hasMedia) {
                PlayerContainer(
                    sheet,
                    barColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    screenColor = MaterialTheme.colorScheme.surface,
                ) {
                // Registered after the NavHost's, so it wins while the player is open.
                SheetBackHandler(sheet)
                // Lyrics take the cover's place: no big cover to fly to.
                LaunchedEffect(lyricsOpen) { if (lyricsOpen) sheet.targetArt = null }
                NowPlayingScreen(
                    player = player,
                    liked = like?.takeIf { signedIn && it.videoId == currentSongId }?.liked,
                    onToggleLike = account::toggleLike,
                    loadLyrics = repository::lyrics,
                    lyricsOpen = lyricsOpen,
                    onLyricsOpenChange = { lyricsOpen = it },
                    onCollapse = { sheet.close() },
                    onOpenArtist = { id ->
                        sheet.close()
                        navController.navigate(artistRoute(id))
                    },
                    artworkModifier = remember(sheet) { Modifier.sheetTargetArt(sheet) },
                    isActive = { sheet.isShown },
                    isSettledOpen = { sheet.progress.value >= 1f },
                )
                }
                FlyingArtwork(sheet, playerState.artworkUrl, ARTWORK_CORNER)
            }
        }
    }
}

/** Whether the phone has a working internet connection, kept up to date. */
@Composable
private fun rememberOnline(): State<Boolean> {
    val context = LocalContext.current
    val online = remember { mutableStateOf(true) }
    DisposableEffect(context) {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        fun check() = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        online.value = check()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                online.value = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }

            override fun onLost(network: Network) {
                online.value = check()
            }
        }
        connectivity.registerDefaultNetworkCallback(callback)
        onDispose { connectivity.unregisterNetworkCallback(callback) }
    }
    return online
}

private val TAB_ROUTES = Tab.entries.map { it.route }.toSet()

/**
 * How a page comes in. Between tabs: a quick fade through, as they're side by side rather
 * than one inside another. Into a page (an album, Settings): it slides a little in from the
 * side it's going (right going in, left coming back), fading as it comes. Going back follows
 * the back gesture, so it can be peeked at and let go.
 */
private fun pageEnter(from: String?, to: String?, pop: Boolean): EnterTransition =
    if (from in TAB_ROUTES && to in TAB_ROUTES) {
        fadeIn(tween(TAB_FADE_IN_MS, delayMillis = TAB_FADE_OUT_MS)) + scaleIn(tween(TAB_FADE_IN_MS, delayMillis = TAB_FADE_OUT_MS), initialScale = 0.97f)
    } else {
        slideInHorizontally(tween(PAGE_MS, easing = EMPHASIZED)) { width -> (if (pop) -width else width) / PAGE_SHIFT } +
            fadeIn(tween(PAGE_MS / 2, delayMillis = PAGE_MS / 6))
    }

private fun pageExit(from: String?, to: String?, pop: Boolean): ExitTransition =
    if (from in TAB_ROUTES && to in TAB_ROUTES) {
        fadeOut(tween(TAB_FADE_OUT_MS))
    } else {
        slideOutHorizontally(tween(PAGE_MS, easing = EMPHASIZED)) { width -> (if (pop) width else -width) / PAGE_SHIFT } +
            fadeOut(tween(PAGE_MS / 3))
    }

private const val TAB_FADE_OUT_MS = 90
private const val TAB_FADE_IN_MS = 210
private const val PAGE_MS = 300
/** A page slides a tenth of the screen, enough to say which way you went. */
private const val PAGE_SHIFT = 10
private val EMPHASIZED = CubicBezierEasing(0.2f, 0f, 0f, 1f)
