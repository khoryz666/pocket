package io.github.khoryz666.pocket.ui

import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import io.github.khoryz666.pocket.app
import io.github.khoryz666.pocket.sync.SyncServer
import io.github.khoryz666.pocket.sync.SyncState
import io.github.khoryz666.pocket.sync.parseCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Also what you see first, when there are no songs yet. */
@Composable
fun SyncScreen(/** Null when there is nowhere to go back to. */ onBack: (() -> Unit)?) {
    val app = LocalContext.current.app
    val state by app.sync.state.collectAsStateWithLifecycle()
    val songs by app.library.songs.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Header(if (onBack == null) "Pocket" else "Sync", onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
            Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally,
        ) {
            BigPocket(state, songs.size)
            if (state.paired) Status(state) else {
                Step("1", "Same Wi-Fi")
                Step("2", "On the computer, run", "pocket")
            }
            Pairing(state.paired)
            Address(state)
        }
    }
}

/** How many songs are in it, or which one is going in. */
@Composable
private fun BigPocket(state: SyncState, count: Int) = Column(Modifier.widthIn(max = 220.dp).fillMaxWidth()) {
    Box(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 34.dp)) {
        if (count > 0 || state.arriving != null)
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)))
    }
    Column(
        Modifier.overlap(20.dp).fillMaxWidth().backPocket(Cloth, Thread).heightIn(min = 220.dp).padding(start = 28.dp, end = 28.dp, top = 40.dp, bottom = 40.dp),
        Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        val arriving = state.arriving
        if (arriving == null) return@Column Text("$count", style = MaterialTheme.typography.displayLarge, color = OnCloth)
        Text("${arriving.number}/${arriving.of}", style = MaterialTheme.typography.displayMedium, color = OnCloth, maxLines = 1)
        val rest = OnCloth.copy(alpha = 0.3f)
        val thread = Thread
        Canvas(Modifier.fillMaxWidth().height(6.dp)) {
            val done = (arriving.number - 1f) / arriving.of
            sew(rest, from = done, width = 3.dp)
            sew(thread, to = done, width = 3.dp)
        }
    }
}

@Composable
private fun Status(state: SyncState) {
    // Counts the minutes while the screen is open.
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(30_000); value = System.currentTimeMillis() } }
    val error = state.error
    Text(
        when {
            state.arriving != null -> state.arriving.name.substringBeforeLast('.')
            error != null -> error
            state.lastSync > 0 -> "Synced " + ago(state.lastSync, maxOf(now, state.lastSync))
            else -> "Waiting for your computer"
        },
        style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
    )
}

private fun ago(time: Long, now: Long) =
    if (now - time < 60_000) "just now" else DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString()

@Composable
private fun Step(number: String, text: String, command: String? = null) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    Text(number, style = MaterialTheme.typography.headlineMedium)
    Text(text, style = MaterialTheme.typography.titleMedium)
    if (command != null) Text(
        command, Modifier.background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp)).padding(10.dp, 6.dp),
        MaterialTheme.colorScheme.onSurface, fontFamily = FontFamily.Monospace,
    )
}

/** Scan the code, or type it. */
@Composable
private fun Pairing(paired: Boolean) {
    val context = LocalContext.current
    var typing by rememberSaveable { mutableStateOf(false) }
    val scan = rememberLauncherForActivityResult(ScanContract()) { result ->
        val text = result.contents ?: return@rememberLauncherForActivityResult
        val code = parseCode(text)
        if (code != null) context.app.sync.pair(code) else Toast.makeText(context, "Not a Pocket code", Toast.LENGTH_LONG).show()
    }
    fun scan() = scan.launch(
        ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setBeepEnabled(false).setOrientationLocked(false).setPrompt("Point at the code"),
    )
    val plain = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)
    if (paired) Row {
        TextButton(onClick = ::scan, colors = plain) { Text("Scan again") }
        TextButton(onClick = { typing = true }, colors = plain) { Text("Type code") }
    } else Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        RivetButton("Scan code", Icons.Rounded.QrCodeScanner, Modifier.fillMaxWidth(), ::scan)
        TextButton(onClick = { typing = true }, colors = plain) { Text("Type code") }
    }
    if (typing) {
        var text by rememberSaveable { mutableStateOf("") }
        val code = parseCode(text)
        AlertDialog(
            onDismissRequest = { typing = false },
            title = { Text("Code") },
            text = {
                OutlinedTextField(
                    text, { text = it }, singleLine = true, label = { Text("16 letters and digits") },
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                )
            },
            confirmButton = { TextButton(onClick = { code?.let(context.app.sync::pair); typing = false }, enabled = code != null) { Text("Pair") } },
            dismissButton = { TextButton(onClick = { typing = false }) { Text("Cancel") } },
        )
    }
}

/** For networks, such as a university's, that do not let devices find each other. */
@Composable
private fun Address(state: SyncState) {
    var addresses by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(state) { while (true) { addresses = withContext(Dispatchers.IO) { SyncServer.addresses() }; delay(5_000) } }
    val address = addresses.firstOrNull() ?: return
    // Monospace also because Barlow draws two dashes as one.
    if (state.arriving == null) Text(
        "Not found? Run\npocket --phone $address", textAlign = TextAlign.Center, fontFamily = FontFamily.Monospace,
        style = MaterialTheme.typography.labelSmall, color = Quiet,
    )
}
