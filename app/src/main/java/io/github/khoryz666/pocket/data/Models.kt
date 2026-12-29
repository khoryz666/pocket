package io.github.khoryz666.pocket.data

import java.text.Collator
import java.text.Normalizer
import kotlinx.serialization.Serializable

@Serializable
data class Song(
    /** Name in the music folder, the same as on the computer. No two songs share one. */
    val file: String,
    val size: Long,
    /** When the file last changed on the computer, in milliseconds since 1970. */
    val modified: Long,
    val sha256: String,
    /**
     * Made from the sound alone, so it stays the same when ytcut renames the song or edits its tags.
     * Favourites and playlists use it. Two copies of a song share it.
     */
    val audioId: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val hasCover: Boolean,
)

@Serializable
data class Playlist(val id: String, val name: String, /** [Song.audioId]s */ val songs: List<String> = emptyList())

@Serializable
enum class Sort(val label: String) { NEWEST("New"), TITLE("Title"), ARTIST("Artist") }

/** What the person made on this phone, as opposed to what came from the computer. */
@Serializable
data class UserData(
    /** [Song.audioId]s, the latest first. */
    val favourites: List<String> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val sort: Sort = Sort.NEWEST,
)

fun List<Song>.sorted(by: Sort): List<Song> {
    val words = Collator.getInstance()
    return when (by) {
        Sort.NEWEST -> sortedWith(compareByDescending<Song> { it.modified }.thenBy(words) { it.title })
        Sort.TITLE -> sortedWith(compareBy(words) { it.title })
        // Songs without an artist go last.
        Sort.ARTIST -> sortedWith(compareBy<Song> { it.artist.isEmpty() }.thenBy(words) { it.artist }.thenBy(words) { it.title })
    }
}

/** Songs that have every word of [query] in the title, artist or file name, ignoring case and accents. */
fun List<Song>.search(query: String): List<Song> {
    val words = query.folded().split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return this
    return filter { song ->
        val text = "${song.title}\n${song.artist}\n${song.file}".folded()
        words.all { it in text }
    }
}

private val marks = Regex("\\p{Mn}+")

private fun String.folded() = Normalizer.normalize(this, Normalizer.Form.NFKD).replace(marks, "").lowercase()

/** The songs of a list of [Song.audioId]s, in its order, without those that are not on the phone. */
fun List<Song>.pick(audioIds: List<String>): List<Song> {
    val byId = associateBy { it.audioId }
    return audioIds.mapNotNull { byId[it] }
}
