package io.github.khoryz666.pocket.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.khoryz666.pocket.app
import io.github.khoryz666.pocket.data.Sort
import io.github.khoryz666.pocket.data.search
import io.github.khoryz666.pocket.data.sorted

@Composable
fun SongsScreen(query: String, onQuery: (String) -> Unit, onSync: () -> Unit) {
    val app = LocalContext.current.app
    val loaded by app.library.loaded.collectAsStateWithLifecycle()
    val songs by app.library.songs.collectAsStateWithLifecycle()
    val user by app.library.user.collectAsStateWithLifecycle()
    val player by app.player.state.collectAsStateWithLifecycle()
    val sync by app.sync.state.collectAsStateWithLifecycle()
    val sorted = remember(songs, user.sort) { songs.sorted(user.sort) }
    val shown = remember(sorted, query) { sorted.search(query) }
    val focus = LocalFocusManager.current
    var searching by rememberSaveable { mutableStateOf(false) }
    if (!loaded) return
    // Nothing to list yet: this is where songs come from.
    if (songs.isEmpty()) return SyncScreen(onBack = null)

    fun stopSearch() {
        searching = false
        onQuery("")
    }

    Column(Modifier.fillMaxSize()) {
        if (searching || query.isNotEmpty()) {
            BackHandler(onBack = ::stopSearch)
            SearchField(query, onQuery, takeFocus = searching, onClose = ::stopSearch)
        } else Header("Songs") {
            IconButton(onClick = { searching = true }) { Icon(Icons.Rounded.Search, "Search") }
            val arriving = sync.arriving
            if (arriving != null) TextButton(onClick = onSync, colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)) { Text("${arriving.number}/${arriving.of}") }
            else IconButton(onClick = onSync) {
                if (sync.error != null) Icon(Icons.Rounded.SyncProblem, "Sync, not finished")
                else Icon(Icons.Rounded.Sync, "Sync")
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            for (sort in Sort.entries) Choice(
                sort.label, user.sort == sort, LocalContentColor.current, LocalContentColor.current,
                MaterialTheme.typography.titleSmall, Role.RadioButton,
            ) { app.library.setSort(sort) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { focus.clearFocus(); app.player.shuffle(shown) }, enabled = shown.isNotEmpty()) { Icon(Icons.Rounded.Shuffle, "Shuffle these songs") }
        }
        if (shown.isEmpty()) return@Column Nothing(Icons.Rounded.SearchOff, "Nothing found")
        val list = rememberLazyListState()
        // A new search or order starts at the top. Coming back to this screen does not.
        var last by rememberSaveable { mutableStateOf("${user.sort}$query") }
        LaunchedEffect(user.sort, query) {
            if (last != "${user.sort}$query") list.scrollToItem(0)
            last = "${user.sort}$query"
        }
        LazyColumn(Modifier.fillMaxSize(), list) {
            items(shown, key = { it.file }) { song ->
                SongRow(song, playing = player.current?.file == song.file, onClick = {
                    focus.clearFocus()
                    app.player.play(shown, shown.indexOf(song))
                })
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, takeFocus: Boolean, onClose: () -> Unit) {
    val focus = LocalFocusManager.current
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (takeFocus && query.isEmpty()) field.requestFocus() }
    val style = MaterialTheme.typography.headlineMedium.copy(color = MaterialTheme.colorScheme.onBackground)
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Close search") }
        BasicTextField(
            query, onQuery, Modifier.weight(1f).focusRequester(field).semantics { contentDescription = "Search songs or artists" },
            singleLine = true, textStyle = style, cursorBrush = SolidColor(LocalContentColor.current),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        ) { text ->
            Box {
                if (query.isEmpty()) Text("Search", style = style, color = Quiet)
                text()
            }
        }
        if (query.isNotEmpty()) IconButton(onClick = { onQuery(""); field.requestFocus() }) { Icon(Icons.Rounded.Close, "Clear") }
    }
}
