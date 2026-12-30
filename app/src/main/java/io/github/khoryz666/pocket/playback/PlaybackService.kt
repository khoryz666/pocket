package io.github.khoryz666.pocket.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.UnshuffledShuffleOrder
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.khoryz666.pocket.app
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The queue as it was left. */
@Serializable
private data class SavedQueue(
    val files: List<String>, val orders: List<Int>, val current: Int, val positionMs: Long, val shuffle: Boolean, val repeat: Int,
)

/**
 * Plays in the background. Media3 adds the notification, the lock screen, headset buttons and pausing for calls.
 *
 * Shuffle is done by moving the songs, not by ExoPlayer's own shuffle, which hides the order: "Play next" would land
 * anywhere, and the queue could not be rearranged. ExoPlayer only keeps the switch.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val scope = MainScope()
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private val queueFile by lazy { File(filesDir, "queue.json") }
    private var saving: Job? = null
    /** Songs in a row that could not be played. */
    private var failures = 0

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true) // Pause when headphones are unplugged.
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.setShuffleOrder(UnshuffledShuffleOrder(0))
        player.addListener(listener)

        val open = PendingIntent.getActivity(
            this, 0, packageManager.getLaunchIntentForPackage(packageName)!!, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val musicDir = File(filesDir, "music").canonicalFile
        session = MediaSession.Builder(this, ShufflingPlayer()).setSessionActivity(open).setCallback(object : MediaSession.Callback {
            // Items lose their address on the way here; put it back, restricted to the app's music folder.
            override fun onAddMediaItems(
                session: MediaSession, controller: MediaSession.ControllerInfo, items: MutableList<MediaItem>,
            ): ListenableFuture<MutableList<MediaItem>> =
                Futures.immediateFuture(items.mapNotNullTo(mutableListOf()) { item ->
                    val uri = item.requestMetadata.mediaUri?.takeIf { u ->
                        u.scheme == "file" && u.path?.let { p ->
                            runCatching { File(p).canonicalPath.startsWith(musicDir.path + File.separator) }.getOrDefault(false)
                        } == true
                    } ?: return@mapNotNullTo null
                    item.buildUpon().setUri(uri).build()
                })
        }).build()

        scope.launch {
            app.library.loaded.first { it }
            restore()
            // Songs that a sync removed leave the queue. The one playing may end first.
            app.library.songs.collect { songs ->
                val here = songs.mapTo(HashSet()) { it.file }
                for (i in player.mediaItemCount - 1 downTo 0) {
                    if (i != player.currentMediaItemIndex && player.getMediaItemAt(i).songFile !in here) player.removeMediaItem(i)
                }
            }
        }
        scope.launch { app.sleep.collectLatest(::sleep) }
        scope.launch {
            while (true) {
                delay(10_000)
                if (player.isPlaying) save()
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
                )
            ) save()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) app.sleep.value = null
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_ENDED) app.sleep.value = null
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) failures = 0
        }

        override fun onPlayerError(error: PlaybackException) {
            // Go past a song that cannot be played, but not around and around.
            if (++failures < player.mediaItemCount && player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
            } else {
                failures = 0
                player.pause()
            }
        }
    }

    /**
     * What the session controls. It moves the songs when the switch is pressed. A listener would be too late: the
     * session cannot follow a queue that changes while it is being told about another change, and stops the app.
     */
    private inner class ShufflingPlayer : ForwardingPlayer(player) {
        override fun setShuffleModeEnabled(enabled: Boolean) {
            val current = player.currentMediaItem
            if (current != null) {
                val all = List(player.mediaItemCount, player::getMediaItemAt)
                if (enabled) {
                    arrange(emptyList(), (all - current).shuffled())
                } else {
                    val sorted = all.sortedBy { it.queueOrder }
                    val at = sorted.indexOf(current)
                    arrange(sorted.take(at), sorted.drop(at + 1))
                }
            }
            super.setShuffleModeEnabled(enabled)
        }
    }

    /** Puts songs before and after the current one, which plays on without a gap. */
    private fun arrange(before: List<MediaItem>, after: List<MediaItem>) {
        player.removeMediaItems(player.currentMediaItemIndex + 1, player.mediaItemCount)
        player.removeMediaItems(0, player.currentMediaItemIndex)
        player.addMediaItems(after)
        player.addMediaItems(0, before)
    }

    private suspend fun sleep(timer: SleepTimer?) {
        player.volume = 1f
        player.pauseAtEndOfMediaItems = timer != null && timer.atMs == null
        val at = timer?.atMs ?: return
        val fade = 10_000L
        delay(at - System.currentTimeMillis() - fade)
        try {
            while (true) {
                val left = at - System.currentTimeMillis()
                if (left <= 0) break
                player.volume = (left.toFloat() / fade).coerceIn(0f, 1f)
                delay(100)
            }
            player.pause()
        } finally {
            player.volume = 1f
        }
        app.sleep.value = null
    }

    /** Saves a moment later, so that a burst of changes is written once. */
    private fun save() {
        if (saving?.isActive == true) return
        saving = scope.launch {
            delay(500)
            saveNow()
        }
    }

    private fun saveNow() {
        val items = List(player.mediaItemCount, player::getMediaItemAt)
        // Nothing to save before the old queue is back, or it would be lost.
        if (items.isEmpty()) return
        val queue = SavedQueue(
            items.map { it.songFile }, items.map { it.queueOrder }, player.currentMediaItemIndex, player.currentPosition,
            player.shuffleModeEnabled, player.repeatMode,
        )
        runCatching {
            val next = File(queueFile.path + ".new")
            next.writeText(Json.encodeToString(SavedQueue.serializer(), queue))
            next.renameTo(queueFile)
        }
    }

    /** The queue of last time, paused where it was, unless something plays already. */
    private fun restore() {
        val saved = runCatching { Json.decodeFromString(SavedQueue.serializer(), queueFile.readText()) }.getOrNull() ?: return
        if (player.mediaItemCount > 0 || saved.files.size != saved.orders.size) return
        val songs = app.library.songs.value.associateBy { it.file }
        val items = saved.files.zip(saved.orders).map { (file, order) -> songs[file]?.toQueueItem(app.library, order) }
        // On the player itself, which moves nothing.
        player.shuffleModeEnabled = saved.shuffle
        player.repeatMode = saved.repeat
        val current = items.getOrNull(saved.current)
        val present = items.filterNotNull()
        if (present.isEmpty()) return
        player.setMediaItems(present, maxOf(0, present.indexOf(current)), if (current != null) saved.positionMs else 0)
        player.prepare()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = session

    /** Swiping the app away keeps the music, unless it was paused. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        saveNow()
        scope.cancel()
        session.release()
        player.release()
        super.onDestroy()
    }
}
