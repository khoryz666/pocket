@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.khoryz666.pocket.ui

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil.compose.AsyncImage
import io.github.khoryz666.pocket.app
import io.github.khoryz666.pocket.data.Song
import io.github.khoryz666.pocket.playback.PlayerState
import io.github.khoryz666.pocket.playback.SleepTimer
import java.util.Date
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** The card, pulled out of the pocket. What works it is on the pocket. */
@Composable
fun NowPlayingScreen(onClose: () -> Unit, onArtist: (String) -> Unit) {
    val app = LocalContext.current.app
    val state by app.player.state.collectAsStateWithLifecycle()
    val songs by app.library.songs.collectAsStateWithLifecycle()
    val current = state.current ?: return LaunchedEffect(Unit) { onClose() }
    // Null for a song that a sync removed while it plays.
    val song = songs.find { it.file == current.file }

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (maxWidth > maxHeight) Row(Modifier.fillMaxSize()) {
            SongCard(
                state, song, onClose, onArtist, RoundedCornerShape(24.dp),
                Modifier.weight(1f).fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)).padding(12.dp),
            )
            Column(
                Modifier.weight(1f).fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).pocketFront(Cloth, Thread).verticalScroll(rememberScrollState())
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Bottom)).padding(top = 40.dp, bottom = 12.dp),
                Arrangement.Center,
            ) { Controls(state, song) }
        } else Column(Modifier.fillMaxSize()) {
            SongCard(
                state, song, onClose, onArtist, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(start = 20.dp, end = 20.dp, top = 12.dp),
                hidden = true,
            )
            Column(
                Modifier.overlap(OVERLAP).fillMaxWidth().pocketFront(Cloth, Thread)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(top = 40.dp, bottom = 12.dp),
            ) { Controls(state, song) }
        }
    }
}

@Composable
private fun SongCard(
    state: PlayerState, song: Song?, onClose: () -> Unit, onArtist: (String) -> Unit, shape: RoundedCornerShape, modifier: Modifier,
    /** Its lower end is inside the pocket. */
    hidden: Boolean = false,
) = Surface(modifier, shape, MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
    val app = LocalContext.current.app
    val current = state.current ?: return@Surface
    val user by app.library.user.collectAsStateWithLifecycle()
    Column(Modifier.padding(bottom = if (hidden) OVERLAP + 8.dp else 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.SpaceBetween) {
            IconButton(onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Close", Modifier.size(32.dp)) }
            if (song != null) {
                val favourite = song.audioId in user.favourites
                IconButton(onClick = { app.library.toggleFavourite(song) }) {
                    Icon(
                        if (favourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (favourite) "Unfavourite" else "Favourite",
                        Modifier.size(28.dp), tint = if (favourite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp)) {
            val room = maxHeight > 260.dp
            Column(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp, Alignment.Bottom)) {
                if (room) Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                    val picture = song?.let(app.library::cover)
                    if (picture == null) Record(state.isPlaying, Modifier.fillMaxSize())
                    else AsyncImage(picture, null, Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                }
                // As large as there is room for.
                BasicText(
                    current.title, if (room) Modifier.heightIn(max = 132.dp) else Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.displayLarge.copy(color = MaterialTheme.colorScheme.onSurface, lineHeight = 1.02.em),
                    autoSize = TextAutoSize.StepBased(minFontSize = 20.sp, maxFontSize = 56.sp, stepSize = 2.sp),
                    maxLines = 4, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (current.artist.isNotEmpty()) Text(
            current.artist, Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Songs by this artist") { onArtist(current.artist) }
                .padding(8.dp),
            style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant,
        ) else Spacer(Modifier.height(12.dp))
        state.error?.let { Text(it, Modifier.padding(horizontal = 24.dp)) }
        Seam(state, app.player::seekTo)
    }
}

/** Where the song is: sewn behind, still open ahead. Drag the needle. */
@Composable
private fun Seam(state: PlayerState, onSeek: (Long) -> Unit) {
    var held by remember(state.current?.id) { mutableStateOf<Float?>(null) }
    val length = state.durationMs.coerceAtLeast(1)
    val at = held ?: (state.positionMs.toFloat() / length).coerceIn(0f, 1f)
    val sewn = MaterialTheme.colorScheme.primary
    val open = MaterialTheme.colorScheme.outlineVariant
    Column(Modifier.padding(horizontal = 18.dp)) {
        Slider(
            at, { held = it }, Modifier.semantics { contentDescription = "Position in the song" }, enabled = state.durationMs > 0,
            onValueChangeFinished = { held?.let { onSeek((it * length).toLong()) }; held = null },
            thumb = { Box(Modifier.size(12.dp, 32.dp).background(sewn, CircleShape)) },
            track = {
                Canvas(Modifier.fillMaxWidth().height(12.dp)) {
                    sew(open, from = at, width = 3.dp)
                    sew(sewn, to = at, width = 3.dp)
                }
            },
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), Arrangement.SpaceBetween) {
            for (time in listOf((at * state.durationMs).toLong(), state.durationMs)) Text(clock(time), style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun Controls(state: PlayerState, song: Song?) {
    val app = LocalContext.current.app
    val timer by app.sleep.collectAsStateWithLifecycle()
    var queue by rememberSaveable { mutableStateOf(false) }
    var sleep by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }

    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        IconButton(onClick = app.player::previous, Modifier.size(64.dp)) { Icon(Icons.Rounded.SkipPrevious, "Previous", Modifier.size(44.dp), tint = OnCloth) }
        Rivet(state.isPlaying, 88.dp, MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.onSecondary, app.player::togglePlay)
        IconButton(onClick = app.player::next, Modifier.size(64.dp)) { Icon(Icons.Rounded.SkipNext, "Next", Modifier.size(44.dp), tint = OnCloth) }
    }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 16.dp), Arrangement.SpaceEvenly) {
        Switch(Icons.Rounded.Shuffle, if (state.shuffle) "Shuffle, on" else "Shuffle, off", state.shuffle, app.player::toggleShuffle)
        when (state.repeat) {
            Player.REPEAT_MODE_ONE -> Switch(Icons.Rounded.RepeatOne, "Repeat, this song", true, app.player::cycleRepeat)
            Player.REPEAT_MODE_ALL -> Switch(Icons.Rounded.Repeat, "Repeat, on", true, app.player::cycleRepeat)
            else -> Switch(Icons.Rounded.Repeat, "Repeat, off", false, app.player::cycleRepeat)
        }
        Switch(Icons.Rounded.Bedtime, if (timer != null) "Sleep timer, on" else "Sleep timer, off", timer != null) { sleep = true }
        if (song != null) Switch(Icons.AutoMirrored.Rounded.PlaylistAdd, "Add to list", false) { adding = true }
        Switch(Icons.AutoMirrored.Rounded.QueueMusic, "Queue", false) { queue = true }
    }

    if (queue) QueueSheet(state) { queue = false }
    if (sleep) SleepSheet(timer, { app.sleep.value = it }) { sleep = false }
    if (adding && song != null) AddToPlaylist(song) { adding = false }
}

/** An icon, sewn under while it is on. */
@Composable
private fun Switch(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) = IconButton(onClick, Modifier.size(56.dp)) {
    Icon(
        icon, label, Modifier.then(if (on) Modifier.stitchedUnder(Thread) else Modifier).padding(bottom = 6.dp).size(28.dp),
        tint = if (on) Thread else OnCloth,
    )
}

@Composable
private fun QueueSheet(state: PlayerState, onClose: () -> Unit) {
    val app = LocalContext.current.app
    Sheet("Next", onClose) {
        // A copy that follows the finger. The player is told once, when the song is let go.
        var queue by remember(state.upNext) { mutableStateOf(state.upNext) }
        val list = rememberLazyListState()
        val reorder = rememberReorderableLazyListState(list) { from, to ->
            val f = queue.indexOfFirst { it.id == from.key }
            val t = queue.indexOfFirst { it.id == to.key }
            if (f >= 0 && t >= 0) queue = queue.toMutableList().apply { add(t, removeAt(f)) }
        }
        if (queue.isEmpty()) return@Sheet Nothing(Icons.AutoMirrored.Rounded.QueueMusic, "Empty")
        // Not the full height, which would put the title under the clock.
        LazyColumn(Modifier.fillMaxWidth().fillMaxHeight(0.85f), list) {
            items(queue, key = { it.id }) { entry ->
                ReorderableItem(reorder, entry.id) { held ->
                    Row(
                        Modifier.fillMaxWidth().background(if (held) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surface)
                            .clickable { app.player.jumpTo(entry) }.padding(start = 24.dp, end = 8.dp).stitchedUnder(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SongText(entry.title, entry.artist, Modifier.weight(1f).padding(vertical = 10.dp))
                        IconButton(onClick = { app.player.remove(entry) }) {
                            Icon(Icons.Rounded.Close, "Take ${entry.title} out", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = {}, Modifier.draggableHandle(onDragStopped = {
                            app.player.move(entry, queue.indexOfFirst { it.id == entry.id })
                        })) { Icon(Icons.Rounded.DragHandle, "Drag to move ${entry.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SleepSheet(timer: SleepTimer?, onTimer: (SleepTimer?) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    fun set(to: SleepTimer?) {
        onTimer(to)
        onClose()
    }
    val title = when {
        timer == null -> "Sleep"
        timer.atMs == null -> "Stops after this song"
        else -> "Stops at " + DateFormat.getTimeFormat(context).format(Date(timer.atMs))
    }
    Sheet(title, onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), Arrangement.SpaceBetween) {
                for (minutes in listOf(15, 30, 45, 60)) Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { set(SleepTimer(System.currentTimeMillis() + minutes * 60_000L)) }
                        .padding(vertical = 14.dp).semantics(mergeDescendants = true) { contentDescription = "$minutes minutes" },
                    contentAlignment = Alignment.Center,
                ) { Text("$minutes", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary) }
            }
            SheetRow("After this song", null) { set(SleepTimer(null)) }
            if (timer != null) SheetRow("Off", null) { set(null) }
        }
    }
}
