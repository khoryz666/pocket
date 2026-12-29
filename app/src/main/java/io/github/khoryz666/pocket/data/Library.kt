package io.github.khoryz666.pocket.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** What a song file says about itself. */
data class Tags(/** See [Song.audioId]. Null when the sound cannot be read. */ val audioId: String?, val title: String?, val artist: String?, val durationMs: Long, val cover: ByteArray?)

/** A song that the computer has. */
data class Offer(val file: String, val size: Long, val modified: Long, val sha256: String)

/** The songs on this phone, and the favourites and playlists made from them. Everything is under [dir]. */
class Library(private val dir: File, private val scope: CoroutineScope, private val readTags: (File) -> Tags) {
    private val json = Json { ignoreUnknownKeys = true }
    private val music = File(dir, "music")
    private val covers = File(dir, "covers")
    private val index = File(dir, "songs.json")
    private val userFile = File(dir, "user.json")

    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = _songs.asStateFlow()

    private val _user = MutableStateFlow(UserData())
    val user: StateFlow<UserData> = _user.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    /** False until the saved songs and playlists have been read. */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    fun file(song: Song) = File(music, song.file)
    fun cover(song: Song): File? = if (song.hasCover) File(covers, song.sha256) else null

    /** Call once, before anything else. */
    fun load() {
        music.mkdirs()
        covers.mkdirs()
        _user.value = read(userFile, UserData.serializer()) ?: UserData()
        _songs.value = read(index, ListSerializer(Song.serializer())).orEmpty().filter { file(it).length() == it.size }
        _loaded.value = true
    }

    // ---- Songs. Only the computer changes them, one sync at a time. ----

    /** Where a song is written while it arrives. */
    val incoming = File(dir, "incoming")
    val freeSpace: Long get() = dir.usableSpace

    /** The offered songs that are not here yet, or are here with other contents. */
    fun missing(offers: List<Offer>): List<Offer> {
        val here = _songs.value.associate { it.file to it.sha256 }
        return offers.filter { here[it.file] != it.sha256 }
    }

    /** Takes [incoming], already checked against [offer], into the library. */
    fun add(offer: Offer) {
        val tags = readTags(incoming)
        val (title, artist) = nameParts(offer.file)
        val hasCover = tags.cover != null && runCatching { File(covers, offer.sha256).writeBytes(tags.cover) }.isSuccess
        if (!incoming.renameTo(File(music, offer.file))) throw IOException("cannot save ${offer.file}")
        val song = Song(
            file = offer.file, size = offer.size, modified = offer.modified, sha256 = offer.sha256,
            audioId = tags.audioId ?: offer.sha256, title = tags.title ?: title, artist = tags.artist ?: artist,
            durationMs = tags.durationMs, hasCover = hasCover,
        )
        _songs.update { all -> all.filter { it.file != song.file } + song }
    }

    /** Makes the phone match the computer after all missing songs arrived. Returns how many songs went away. */
    fun finish(offers: List<Offer>): Int {
        val offered = offers.associateBy { it.file }
        val before = _songs.value
        val kept = before.mapNotNull { song -> offered[song.file]?.let { song.copy(modified = it.modified) } }
        _songs.value = kept
        saveSongs()
        music.listFiles()?.filter { it.name !in offered }?.forEach { it.delete() }
        val used = kept.mapTo(HashSet()) { it.sha256 }
        covers.listFiles()?.filter { it.name !in used }?.forEach { it.delete() }
        return before.size - kept.size
    }

    fun saveSongs() = write(index, ListSerializer(Song.serializer()), _songs.value)

    // ---- Favourites and playlists ----

    fun setSort(sort: Sort) = edit { it.copy(sort = sort) }

    fun toggleFavourite(song: Song) = edit {
        it.copy(favourites = if (song.audioId in it.favourites) it.favourites - song.audioId else listOf(song.audioId) + it.favourites)
    }

    fun createPlaylist(name: String, first: Song? = null) = edit {
        it.copy(playlists = it.playlists + Playlist(UUID.randomUUID().toString(), name.trim(), listOfNotNull(first?.audioId)))
    }

    fun renamePlaylist(id: String, name: String) = editPlaylist(id) { it.copy(name = name.trim()) }
    fun deletePlaylist(id: String) = edit { it.copy(playlists = it.playlists.filter { p -> p.id != id }) }
    fun addToPlaylist(id: String, song: Song) = editPlaylist(id) { if (song.audioId in it.songs) it else it.copy(songs = it.songs + song.audioId) }
    fun removeFromPlaylist(id: String, song: Song) = editPlaylist(id) { it.copy(songs = it.songs - song.audioId) }

    /** [shown] is the new order of the songs on the phone. Songs that are not on it now keep their place at the end. */
    fun orderPlaylist(id: String, shown: List<Song>) = editPlaylist(id) {
        val order = shown.map { s -> s.audioId }.filter { a -> a in it.songs }.distinct()
        it.copy(songs = order + (it.songs - order.toSet()))
    }

    private fun editPlaylist(id: String, change: (Playlist) -> Playlist) =
        edit { it.copy(playlists = it.playlists.map { p -> if (p.id == id) change(p) else p }) }

    private fun edit(change: (UserData) -> UserData) {
        _user.update(change)
        // Reads the value when its turn comes, so the last write always has the last change.
        scope.launch(Dispatchers.IO) { synchronized(userFile) { runCatching { write(userFile, UserData.serializer(), _user.value) } } }
    }

    // ---- Files ----

    private fun <T> read(file: File, type: KSerializer<T>): T? =
        runCatching { json.decodeFromString(type, file.readText()) }.getOrNull()

    /** All of the new file or all of the old one, even if the phone dies halfway. */
    private fun <T> write(file: File, type: KSerializer<T>, value: T) {
        val next = File(file.path + ".new")
        FileOutputStream(next).use {
            it.write(json.encodeToString(type, value).toByteArray())
            it.fd.sync()
        }
        if (!next.renameTo(file)) throw IOException("cannot save ${file.name}")
    }
}

/** Title and artist of `Artist - Title.m4a`, which is how ytcut names songs. */
fun nameParts(file: String): Pair<String, String> {
    val name = file.substringBeforeLast('.')
    val artist = name.substringBefore(" - ", "").trim()
    val title = name.substringAfter(" - ", "").trim()
    return if (artist.isEmpty() || title.isEmpty()) name to "" else title to artist
}
