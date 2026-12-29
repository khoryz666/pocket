package io.github.khoryz666.pocket.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import io.github.khoryz666.pocket.data.Library
import io.github.khoryz666.pocket.data.Song
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class QueueEntry(/** Different for each place in the queue. */ val id: String, val file: String, val title: String, val artist: String)

data class PlayerState(
    /** Null when the queue is empty. */
    val current: QueueEntry? = null,
    val upNext: List<QueueEntry> = emptyList(),
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val error: String? = null,
)

/** The screens' side of [PlaybackService]. Use it from the main thread. */
class PlayerConnection(private val context: Context, private val library: Library, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private var connecting: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var clock: Job? = null
    private val waiting = mutableListOf<(MediaController) -> Unit>()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = show(player)
        override fun onPlayerError(error: PlaybackException) {
            val title = _state.value.current?.title.orEmpty()
            _state.update { it.copy(error = "Cannot play $title.") }
        }
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) _state.update { it.copy(error = null) }
        }
    }

    fun connect() {
        if (connecting != null) return
        val future = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync()
        connecting = future
        future.addListener({
            if (connecting !== future) return@addListener // Disconnected meanwhile.
            val c = runCatching { future.get() }.getOrNull()
            if (c == null) {
                connecting = null // The next command tries again.
                return@addListener
            }
            controller = c
            c.addListener(listener)
            show(c)
            waiting.toList().also { waiting.clear() }.forEach { it(c) }
        }, ContextCompat.getMainExecutor(context))
        clock = scope.launch {
            while (true) {
                controller?.let { c -> if (c.isPlaying) _state.update { it.copy(positionMs = c.currentPosition) } }
                delay(500)
            }
        }
    }

    fun disconnect() {
        clock?.cancel()
        controller?.removeListener(listener)
        connecting?.let(MediaController::releaseFuture)
        connecting = null
        controller = null
    }

    private fun command(block: (MediaController) -> Unit) {
        controller?.let { return block(it) }
        waiting += block
        connect()
    }

    // ---- Commands ----

    /** Plays [songs] from [start]. With shuffle on, [start] comes first and the rest is mixed. */
    fun play(songs: List<Song>, start: Int) = play(songs, start, _state.value.shuffle)

    fun shuffle(songs: List<Song>) {
        if (songs.isNotEmpty()) play(songs, Random.nextInt(songs.size), true)
    }

    private fun play(songs: List<Song>, start: Int, shuffle: Boolean) = command { c ->
        // Off and on again, because it is the switching that mixes the queue.
        c.shuffleModeEnabled = false
        c.setMediaItems(songs.mapIndexed { i, s -> s.toQueueItem(library, i) }, start, 0)
        if (shuffle) c.shuffleModeEnabled = true
        c.prepare()
        c.play()
    }

    fun playNext(song: Song) = command { c ->
        val order = c.currentMediaItem?.queueOrder ?: 0
        c.addMediaItem(if (c.mediaItemCount == 0) 0 else c.currentMediaItemIndex + 1, song.toQueueItem(library, order))
        start(c)
    }

    fun addToQueue(song: Song) = command { c ->
        c.addMediaItem(song.toQueueItem(library, LAST))
        start(c)
    }

    /** A song added to an empty queue starts playing. */
    private fun start(c: MediaController) {
        if (c.mediaItemCount > 1) return
        c.prepare()
        c.play()
    }

    fun togglePlay() = command { c ->
        if (c.playWhenReady && c.playbackState != Player.STATE_ENDED && c.playbackState != Player.STATE_IDLE) return@command c.pause()
        if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition(0)
        c.prepare()
        c.play()
    }

    fun next() = command { c ->
        if (!c.hasNextMediaItem()) return@command
        c.seekToNextMediaItem()
        c.prepare()
        c.play()
    }

    /** Back to the start of the song, or to the song before when it has only just begun. */
    fun previous() = command { c ->
        c.seekToPrevious()
        c.prepare()
    }

    fun seekTo(ms: Long) = command { c ->
        c.seekTo(ms)
        _state.update { it.copy(positionMs = ms) }
    }

    fun toggleShuffle() = command { it.shuffleModeEnabled = !it.shuffleModeEnabled }

    fun cycleRepeat() = command {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun jumpTo(entry: QueueEntry) = at(entry) { c, i ->
        c.seekToDefaultPosition(i)
        c.prepare()
        c.play()
    }

    fun remove(entry: QueueEntry) = at(entry) { c, i -> c.removeMediaItem(i) }

    /** Moves [entry] to place [to] in [PlayerState.upNext]. */
    fun move(entry: QueueEntry, to: Int) = at(entry) { c, i ->
        c.moveMediaItem(i, (c.currentMediaItemIndex + 1 + to).coerceAtMost(c.mediaItemCount - 1))
    }

    /** Looks the place up now, as the queue may have moved on since the screen was drawn. */
    private fun at(entry: QueueEntry, block: (MediaController, Int) -> Unit) = command { c ->
        val i = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == entry.id } ?: return@command
        block(c, i)
    }

    // ---- State ----

    private fun show(c: Player) {
        fun entry(i: Int) = c.getMediaItemAt(i).let {
            QueueEntry(it.mediaId, it.songFile, it.mediaMetadata.title?.toString() ?: it.songFile, it.mediaMetadata.artist?.toString().orEmpty())
        }
        val at = c.currentMediaItemIndex
        _state.update {
            it.copy(
                current = if (c.mediaItemCount > 0) entry(at) else null,
                upNext = (at + 1 until c.mediaItemCount).map(::entry),
                isPlaying = c.playWhenReady && (c.playbackState == Player.STATE_READY || c.playbackState == Player.STATE_BUFFERING),
                positionMs = c.currentPosition,
                durationMs = c.duration.coerceAtLeast(0),
                shuffle = c.shuffleModeEnabled,
                repeat = c.repeatMode,
            )
        }
    }
}
