package io.github.khoryz666.pocket.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.github.khoryz666.pocket.data.Library
import io.github.khoryz666.pocket.data.Song
import java.util.UUID

/** Pause when [atMs] comes (milliseconds since 1970), or at the end of the song when it is null. */
data class SleepTimer(val atMs: Long?)

private const val ORDER = "order"
/** The [queueOrder] of songs added to the end. */
const val LAST = Int.MAX_VALUE

/** A song in the queue. [order] is its place when shuffle is off. */
fun Song.toQueueItem(library: Library, order: Int): MediaItem {
    val uri = Uri.fromFile(library.file(this))
    return MediaItem.Builder()
        // One song can be in the queue twice, so the file name alone will not do. It cannot hold a "/".
        .setMediaId("${UUID.randomUUID()}/$file")
        .setUri(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setArtist(artist.ifEmpty { null })
                .setArtworkUri(library.cover(this)?.let(Uri::fromFile))
                .setIsPlayable(true).setIsBrowsable(false)
                .setExtras(Bundle().apply { putInt(ORDER, order) })
                .build(),
        )
        .build()
}

val MediaItem.songFile: String get() = mediaId.substringAfter('/')
val MediaItem.queueOrder: Int get() = mediaMetadata.extras?.getInt(ORDER, LAST) ?: LAST
