@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.khoryz666.pocket.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.khoryz666.pocket.app
import io.github.khoryz666.pocket.data.Song

/** The name of a page, with what you can do there on the right. */
@Composable
fun Header(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) = Row(
    Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = if (onBack == null) 20.dp else 4.dp, end = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    actions()
}

/** A word to choose, sewn under when it is the chosen one. */
@Composable
fun Choice(label: String, chosen: Boolean, colour: Color, thread: Color, style: TextStyle, role: Role, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.selectable(chosen, role = role, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 10.dp), contentAlignment = Alignment.Center,
) {
    Text(
        label, if (chosen) Modifier.stitchedUnder(thread) else Modifier, style = style, maxLines = 1,
        color = if (chosen) colour else colour.copy(alpha = QUIET),
    )
}

/** The one thing to do on a page. */
@Composable
fun RivetButton(label: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) = Button(
    onClick, modifier.heightIn(min = 56.dp), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary, contentColor = MaterialTheme.colorScheme.onSecondary),
) {
    Icon(icon, null)
    Spacer(Modifier.width(8.dp))
    Text(label)
}

/** Title over artist, one line each. */
@Composable
fun SongText(title: String, artist: String, modifier: Modifier = Modifier) = Column(modifier) {
    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (artist.isNotEmpty()) Text(artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Quiet)
}

/** A song in a list, with its menu. The one that plays is a card, like the one in the pocket. */
@Composable
fun SongRow(
    song: Song, playing: Boolean, onClick: () -> Unit,
    /** Being dragged. */
    held: Boolean = false,
    /** Given only inside a playlist. */
    onRemove: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    var menu by rememberSaveable { mutableStateOf(false) }
    val card = playing || held
    Surface(color = if (card) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.background) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 20.dp, end = 4.dp).stitchedUnder(if (card) Color.Transparent else Faint).heightIn(min = 64.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SongText(song.title, song.artist, Modifier.weight(1f).padding(vertical = 8.dp))
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More for ${song.title}", tint = Quiet) }
            trailing()
        }
    }
    if (menu) SongSheet(song, onRemove) { menu = false }
}

@Composable
fun Sheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    // A long sheet stops below the clock.
    ModalBottomSheet(onClose, Modifier.statusBarsPadding(), rememberModalBottomSheetState(skipPartiallyExpanded = true), dragHandle = null) {
        Text(
            title, Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp), style = MaterialTheme.typography.titleLarge,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        content()
    }

/** A line in a [Sheet]. */
@Composable
fun SheetRow(label: String, icon: ImageVector?, enabled: Boolean = true, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(enabled, role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 24.dp),
    Arrangement.spacedBy(20.dp), Alignment.CenterVertically,
) {
    if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (!enabled) Icon(Icons.Rounded.Check, "Already there")
}

@Composable
private fun SongSheet(song: Song, onRemove: (() -> Unit)?, onClose: () -> Unit) {
    val context = LocalContext.current
    val app = context.app
    val user by app.library.user.collectAsStateWithLifecycle()
    val favourite = song.audioId in user.favourites
    var adding by rememberSaveable { mutableStateOf(false) }
    if (adding) return AddToPlaylist(song, onClose)
    fun act(said: String?, action: () -> Unit) {
        action()
        if (said != null) Toast.makeText(context, said, Toast.LENGTH_SHORT).show()
        onClose()
    }
    Sheet(song.title, onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            SheetRow("Play next", Icons.Rounded.SkipNext) { act("Plays next") { app.player.playNext(song) } }
            SheetRow("Queue", Icons.AutoMirrored.Rounded.QueueMusic) { act("Queued") { app.player.addToQueue(song) } }
            SheetRow(if (favourite) "Unfavourite" else "Favourite", if (favourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder) {
                act(null) { app.library.toggleFavourite(song) }
            }
            SheetRow("Add to list", Icons.AutoMirrored.Rounded.PlaylistAdd) { adding = true }
            if (onRemove != null) SheetRow("Take out of list", Icons.Rounded.Close) { act(null, onRemove) }
        }
    }
}

@Composable
fun AddToPlaylist(song: Song, onClose: () -> Unit) {
    val context = LocalContext.current
    val library = context.app.library
    val user by library.user.collectAsStateWithLifecycle()
    var naming by rememberSaveable { mutableStateOf(user.playlists.isEmpty()) }
    fun added(name: String) = Toast.makeText(context, "In $name", Toast.LENGTH_SHORT).show()
    if (naming) {
        return NameDialog("New list", "", onClose) {
            library.createPlaylist(it, song)
            added(it)
        }
    }
    Sheet("Add to list", onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            SheetRow("New list", Icons.Rounded.Add) { naming = true }
            for (playlist in user.playlists) SheetRow(playlist.name, Icons.AutoMirrored.Rounded.QueueMusic, enabled = song.audioId !in playlist.songs) {
                library.addToPlaylist(playlist.id, song)
                added(playlist.name)
                onClose()
            }
        }
    }
}

@Composable
fun NameDialog(title: String, initial: String, onClose: () -> Unit, onName: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
        confirmButton = { TextButton(onClick = { onName(name.trim()); onClose() }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

/** In place of a list that is empty. */
@Composable
fun Nothing(icon: ImageVector, text: String) =
    Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(56.dp), tint = Quiet)
        Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium, color = Quiet)
    }

fun clock(ms: Long): String {
    val s = ms / 1000
    return if (s < 3600) "%d:%02d".format(s / 60, s % 60) else "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
}
