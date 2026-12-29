package io.github.khoryz666.pocket.data

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest

/** Reads a song's tags. A file that Android cannot read still becomes a song, named after its file. */
fun readTags(file: File): Tags {
    var tags = Tags(audioId = null, title = null, artist = null, durationMs = 0, cover = null)
    val reader = MediaMetadataRetriever()
    try {
        reader.setDataSource(file.path)
        fun text(key: Int) = reader.extractMetadata(key)?.trim()?.ifEmpty { null }
        tags = tags.copy(
            title = text(MediaMetadataRetriever.METADATA_KEY_TITLE),
            artist = text(MediaMetadataRetriever.METADATA_KEY_ARTIST),
            durationMs = text(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0,
            cover = reader.embeddedPicture,
        )
    } catch (_: RuntimeException) {
    } finally {
        reader.release()
    }
    return tags.copy(audioId = soundId(file))
}

/** A checksum of the start of the sound and its length, which tags do not change. */
private fun soundId(file: File): String? {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(file.path)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: return null
        extractor.selectTrack(track)
        val hash = MessageDigest.getInstance("SHA-256")
        val buffer = ByteBuffer.allocate(1 shl 20)
        var samples = 0
        while (samples < 200) {
            buffer.clear()
            val n = extractor.readSampleData(buffer, 0)
            if (n < 0) break
            hash.update(buffer.array(), 0, n)
            samples++
            extractor.advance()
        }
        if (samples == 0) return null
        // Two cuts of one song may start the same.
        val format = extractor.getTrackFormat(track)
        if (format.containsKey(MediaFormat.KEY_DURATION)) hash.update(format.getLong(MediaFormat.KEY_DURATION).toString().toByteArray())
        return hex(hash.digest())
    } catch (_: Exception) {
        return null
    } finally {
        extractor.release()
    }
}

fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
