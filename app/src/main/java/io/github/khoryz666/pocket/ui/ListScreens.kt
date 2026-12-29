package io.github.khoryz666.pocket.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.khoryz666.pocket.app
import io.github.khoryz666.pocket.data.pick
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

private const val FAVOURITES = "favourites"

@Composable
fun ListsScreen(onOpen: (String) -> Unit) {
    val library = LocalContext.current.app.library
    val songs by library.songs.collectAsStateWithLifecycle()
    val user by library.user.collectAsStateWithLifecycle()
    var naming by rememberSaveable { mutableStateOf(false) }
    var dressing by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Header("Lists") {
            IconButton(onClick = { dressing = true }) { Icon(Icons.Rounded.Palette, "Colours") }
            IconButton(onClick = { naming = true }) { Icon(Icons.Rounded.Add, "New list") }
        }
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp, 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { ListPocket("Favourites", songs.pick(user.favourites).size, heart = true) { onOpen(FAVOURITES) } }
            items(user.playlists, key = { it.id }) { ListPocket(it.name, songs.pick(it.songs).size, heart = false) { onOpen(it.id) } }
        }
    }
    if (naming) NameDialog("New list", "", { naming = false }) { library.createPlaylist(it) }
    if (dressing) JeansSheet { dressing = false }
}

/** The page behind changes at once, so the sheet stays open to try the others. */
@Composable
private fun JeansSheet(onClose: () -> Unit) {
    val app = LocalContext.current.app
    val worn by app.jeans.collectAsStateWithLifecycle()
    val night = isSystemInDarkTheme()
    Sheet("Colours", onClose) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 24.dp).selectableGroup(), Arrangement.spacedBy(6.dp)) {
            for (jeans in Jeans.entries) Column(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).selectable(jeans == worn, role = Role.RadioButton) { app.wear(jeans) }.padding(6.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
            ) {
                val look = if (night) jeans.night else jeans.day
                Canvas(Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))) {
                    val top = size.height * 0.5f
                    fun line(y: Float) = Path().apply { moveTo(0f, y); quadraticTo(size.width / 2, y + 10.dp.toPx(), size.width, y) }
                    drawRect(look.page)
                    drawRoundRect(look.card, Offset(size.width * 0.18f, top * 0.5f), Size(size.width * 0.64f, top), CornerRadius(5.dp.toPx()))
                    drawPath(line(top).apply { lineTo(size.width, size.height); lineTo(0f, size.height); close() }, look.cloth)
                    drawPath(line(top + 6.dp.toPx()), look.thread, style = thread(1.5.dp))
                    drawCircle(look.rivet, 7.dp.toPx(), Offset(size.width / 2, size.height * 0.82f))
                }
                Text(
                    jeans.label, if (jeans == worn) Modifier.stitchedUnder(MaterialTheme.colorScheme.primary) else Modifier,
                    style = MaterialTheme.typography.labelMedium, maxLines = 1,
                )
            }
        }
    }
}

/** A list as a pocket. Cards stick out when there is something in it. */
@Composable
private fun ListPocket(name: String, count: Int, heart: Boolean, onClick: () -> Unit) = Column(
    Modifier.clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick)
        .clearAndSetSemantics { contentDescription = "$name, $count" },
) {
    Box(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 22.dp)) {
        val card = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)
        if (count > 1) Box(Modifier.padding(start = 14.dp).fillMaxSize().background(MaterialTheme.colorScheme.outlineVariant.compositeOver(MaterialTheme.colorScheme.surface), card))
        if (count > 0) Box(Modifier.padding(top = 10.dp, end = 14.dp).fillMaxSize().background(MaterialTheme.colorScheme.surface, card))
    }
    Column(
        Modifier.overlap(18.dp).fillMaxWidth().backPocket(Cloth, Thread).heightIn(min = 156.dp).padding(start = 16.dp, end = 16.dp, top = 30.dp, bottom = 34.dp),
        Arrangement.SpaceBetween, Alignment.CenterHorizontally,
    ) {
        Text(name, style = MaterialTheme.typography.titleSmall, color = OnCloth, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (heart) Icon(Icons.Rounded.Favorite, null, Modifier.size(24.dp), tint = Thread)
            Text("$count", style = MaterialTheme.typography.displaySmall, color = OnCloth)
        }
    }
}

/** One list, or Favourites, which cannot be renamed, deleted or rearranged. */
@Composable
fun ListScreen(id: String, onBack: () -> Unit) {
    val app = LocalContext.current.app
    val library = app.library
    val all by library.songs.collectAsStateWithLifecycle()
    val user by library.user.collectAsStateWithLifecycle()
    val player by app.player.state.collectAsStateWithLifecycle()
    val playlist = user.playlists.find { it.id == id }
    val ids = if (id == FAVOURITES) user.favourites else playlist?.songs
    // Deleted while it was open.
    if (ids == null) return LaunchedEffect(Unit) { onBack() }

    // A copy that follows the finger. The list is changed once, when the song is let go.
    var songs by remember(all, ids) { mutableStateOf(all.pick(ids)) }
    val list = rememberLazyListState()
    val reorder = rememberReorderableLazyListState(list) { from, to ->
        val f = songs.indexOfFirst { it.file == from.key }
        val t = songs.indexOfFirst { it.file == to.key }
        if (f >= 0 && t >= 0) songs = songs.toMutableList().apply { add(t, removeAt(f)) }
    }
    var menu by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Header(playlist?.name ?: "Favourites", onBack) {
            if (songs.isNotEmpty()) {
                IconButton(onClick = { app.player.shuffle(songs) }) { Icon(Icons.Rounded.Shuffle, "Shuffle") }
                IconButton(onClick = { app.player.play(songs, 0) }) { Icon(Icons.Rounded.PlayArrow, "Play", Modifier.size(32.dp)) }
            }
            if (playlist != null) IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Rename or delete") }
        }
        if (songs.isEmpty()) return@Column if (playlist == null) Nothing(Icons.Rounded.Favorite, "Tap a heart") else Nothing(Icons.AutoMirrored.Rounded.PlaylistAdd, "Tap ⋮ on a song")
        LazyColumn(Modifier.fillMaxSize(), list) {
            items(songs, key = { it.file }) { song ->
                ReorderableItem(reorder, song.file) { held ->
                    SongRow(
                        song, playing = player.current?.file == song.file, onClick = { app.player.play(songs, songs.indexOf(song)) },
                        held = held,
                        onRemove = playlist?.let { { library.removeFromPlaylist(id, song) } },
                    ) {
                        if (playlist != null) IconButton(
                            onClick = {}, Modifier.draggableHandle(onDragStopped = { library.orderPlaylist(id, songs) }),
                        ) { Icon(Icons.Rounded.DragHandle, "Drag to move ${song.title}", tint = Quiet) }
                    }
                }
            }
        }
    }

    if (menu) Sheet(playlist?.name.orEmpty(), { menu = false }) {
        SheetRow("Rename", Icons.Rounded.Edit) { menu = false; renaming = true }
        SheetRow("Delete", Icons.Rounded.Delete) { menu = false; deleting = true }
    }
    if (renaming) NameDialog("Rename", playlist?.name.orEmpty(), { renaming = false }) { library.renamePlaylist(id, it) }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Delete ${playlist?.name}?") },
        text = { Text("The songs stay.") },
        confirmButton = { TextButton(onClick = { deleting = false; library.deletePlaylist(id) }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
    )
}
