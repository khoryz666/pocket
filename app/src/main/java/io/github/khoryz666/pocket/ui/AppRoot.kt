package io.github.khoryz666.pocket.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.github.khoryz666.pocket.app
import io.github.khoryz666.pocket.playback.PlayerState

private const val SONGS = "songs"
private const val LISTS = "lists"
private const val SYNC = "sync"
private const val PLAYING = "playing"

@Composable
fun AppRoot() {
    val app = LocalContext.current.app
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val player by app.player.state.collectAsStateWithLifecycle()
    val sync by app.sync.state.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }

    // A sleeping screen stops the songs that are arriving.
    val view = LocalView.current
    DisposableEffect(sync.arriving != null) {
        view.keepScreenOn = sync.arriving != null
        onDispose { view.keepScreenOn = false }
    }

    fun open(tab: String) {
        nav.popBackStack(SYNC, inclusive = true)
        nav.navigate(tab) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            // A phone on its side has no height to spare for a card.
            val low = LocalConfiguration.current.screenHeightDp < 480
            val card = player.current != null && !low
            fun play() = nav.navigate(PLAYING) { launchSingleTop = true }
            if (route != PLAYING) Column {
                if (card) PocketCard(player, ::play)
                Row(
                    (if (card) Modifier.overlap(OVERLAP) else Modifier).fillMaxWidth().pocketFront(Cloth, Thread)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(top = 26.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val lists = route == LISTS || route?.startsWith("list/") == true
                    for ((tab, label, chosen) in listOf(Triple(SONGS, "Songs", !lists), Triple(LISTS, "Lists", lists))) {
                        // The tab you are in takes you back to its first screen.
                        Choice(label, chosen, OnCloth, Thread, MaterialTheme.typography.titleMedium, Role.Tab, Modifier.weight(1f)) {
                            if (!chosen) open(tab) else if (route != tab) nav.popBackStack(tab, inclusive = false)
                        }
                    }
                    if (low) player.current?.let {
                        Text(
                            it.title, Modifier.weight(2f).clickable(onClickLabel = "Open the player", role = Role.Button, onClick = ::play).padding(12.dp),
                            OnCloth, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Rivet(player.isPlaying, 48.dp, MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.onSecondary, app.player::togglePlay)
                        Spacer(Modifier.width(20.dp))
                    }
                }
            }
        },
    ) { padding ->
        // The playing screen covers the bars, so it takes no padding from them.
        val inside = if (route == PLAYING) Modifier else Modifier.padding(padding)
        NavHost(nav, SONGS, Modifier.fillMaxSize().then(inside), enterTransition = { fadeIn(tween(150)) }, exitTransition = { fadeOut(tween(100)) }) {
            composable(SONGS) { SongsScreen(query, { query = it }, onSync = { nav.navigate(SYNC) { launchSingleTop = true } }) }
            composable(LISTS) { ListsScreen(onOpen = { nav.navigate("list/$it") { launchSingleTop = true } }) }
            composable("list/{id}") { ListScreen(it.arguments?.getString("id").orEmpty(), onBack = { nav.popBackStack("list/{id}", inclusive = true) }) }
            composable(SYNC) { SyncScreen(onBack = { nav.popBackStack(SYNC, inclusive = true) }) }
            composable(
                PLAYING, enterTransition = { slideInVertically(tween(280)) { it } }, popExitTransition = { slideOutVertically(tween(220)) { it } },
            ) {
                NowPlayingScreen(onClose = { nav.popBackStack(PLAYING, inclusive = true) }, onArtist = {
                    query = it
                    nav.popBackStack(PLAYING, inclusive = true)
                    open(SONGS)
                })
            }
        }
    }
}

/** How far a card goes into the pocket. */
val OVERLAP = 28.dp

/** The song that plays, sticking out of the pocket. Pull it out by tapping it. */
@Composable
private fun PocketCard(state: PlayerState, onOpen: () -> Unit) {
    val app = LocalContext.current.app
    val current = state.current ?: return
    Surface(
        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(horizontal = 24.dp),
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp), MaterialTheme.colorScheme.surface, shadowElevation = 6.dp,
    ) {
        Column(Modifier.clickable(onClickLabel = "Open the player", role = Role.Button, onClick = onOpen).padding(bottom = OVERLAP + 6.dp)) {
            Row(Modifier.padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SongText(current.title, current.artist, Modifier.weight(1f).padding(end = 12.dp))
                Rivet(state.isPlaying, 48.dp, Cloth, Thread, app.player::togglePlay)
            }
            val done = if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
            val ahead = MaterialTheme.colorScheme.outlineVariant
            val behind = MaterialTheme.colorScheme.primary
            Canvas(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(8.dp)) {
                sew(ahead, from = done)
                sew(behind, to = done)
            }
        }
    }
}
