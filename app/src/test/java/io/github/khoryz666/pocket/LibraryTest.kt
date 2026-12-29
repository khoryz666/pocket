package io.github.khoryz666.pocket

import io.github.khoryz666.pocket.data.Library
import io.github.khoryz666.pocket.data.Offer
import io.github.khoryz666.pocket.data.Song
import io.github.khoryz666.pocket.data.Sort
import io.github.khoryz666.pocket.data.Tags
import io.github.khoryz666.pocket.data.nameParts
import io.github.khoryz666.pocket.data.pick
import io.github.khoryz666.pocket.data.search
import io.github.khoryz666.pocket.data.sorted
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** In these tests a song's sound is its text up to a `|`, and its tags are the rest. */
fun fakeTags(file: File): Tags {
    val (sound, title) = file.readText().split('|') + ""
    return Tags(sound, title.ifEmpty { null }, null, 1000, null)
}

class LibraryTest {
    @get:Rule val folder = TemporaryFolder()
    private val work = Job()
    private val library by lazy { open() }

    private fun open() = Library(folder.root, CoroutineScope(work), ::fakeTags).also { it.load() }

    private fun Library.put(file: String, text: String, modified: Long = 0): Offer {
        incoming.writeText(text)
        return Offer(file, text.length.toLong(), modified, "sum of $text").also(::add)
    }

    private fun saved() = runBlocking { work.children.forEach { it.join() } }

    @Test fun `a song keeps its place in favourites and playlists when ytcut renames it`() {
        library.put("Old.m4a", "sound")
        library.toggleFavourite(library.songs.value.single())
        library.createPlaylist("Bus", library.songs.value.single())
        val renamed = library.put("New.m4a", "sound|New")
        assertEquals(1, library.finish(listOf(renamed)))
        val song = library.songs.value.single()
        assertEquals("New", song.title)
        assertEquals(listOf(song), library.songs.value.pick(library.user.value.favourites))
        assertEquals(listOf(song), library.songs.value.pick(library.user.value.playlists.single().songs))
        assertEquals(listOf("New.m4a"), File(folder.root, "music").list()!!.toList())
    }

    @Test fun `everything is there after a restart`() {
        library.finish(listOf(library.put("a.mp3", "one"), library.put("b.mp3", "two")))
        library.toggleFavourite(library.songs.value[1])
        library.setSort(Sort.TITLE)
        saved()
        val again = open()
        assertEquals(library.songs.value, again.songs.value)
        assertEquals(library.user.value, again.user.value)
        assertEquals(Sort.TITLE, again.user.value.sort)
    }

    @Test fun `a song whose file is gone or cut short is asked for again`() {
        val a = library.put("a.mp3", "one")
        val b = library.put("b.mp3", "two")
        library.finish(listOf(a, b))
        File(folder.root, "music/a.mp3").writeText("o")
        assertEquals(listOf(a), open().missing(listOf(a, b)))
    }

    @Test fun `damaged files do not stop the app`() {
        File(folder.root, "songs.json").writeText("{")
        File(folder.root, "user.json").writeText("")
        assertTrue(library.loaded.value)
        assertTrue(library.songs.value.isEmpty())
    }

    @Test fun `ordering a playlist keeps songs that are not on the phone now`() {
        val offers = listOf("a", "b", "c").map { library.put("$it.mp3", it) }
        library.createPlaylist("P")
        val id = library.user.value.playlists.single().id
        library.songs.value.forEach { library.addToPlaylist(id, it) }
        library.finish(offers.filter { it.file != "b.mp3" })
        library.orderPlaylist(id, library.songs.value.reversed())
        assertEquals(listOf("c", "a", "b"), library.user.value.playlists.single().songs)
    }

    @Test fun `names are read as ytcut writes them`() {
        assertEquals("Title" to "Artist", nameParts("Artist - Title.m4a"))
        assertEquals("One - Two" to "Artist", nameParts("Artist - One - Two.m4a"))
        assertEquals("望春风" to "", nameParts("望春风.m4a"))
        assertEquals(" - x" to "", nameParts(" - x.mp3"))
    }

    private fun song(title: String, artist: String, modified: Long = 0) =
        Song("$title.m4a", 1, modified, title, title, title, artist, 1, false)

    @Test fun `search ignores case and accents and needs every word`() {
        val songs = listOf(song("Café del mar", "Ana"), song("望春风", "合唱團"), song("Cafe noir", "Bo"))
        assertEquals(listOf("Café del mar", "Cafe noir"), songs.search("CAFE").map { it.title })
        assertEquals(listOf("Café del mar"), songs.search(" ana  café ").map { it.title })
        assertEquals(listOf("望春风"), songs.search("春").map { it.title })
        assertEquals(songs, songs.search("  "))
        assertTrue(songs.search("nothing").isEmpty())
    }

    @Test fun `sorting`() {
        val songs = listOf(song("b", "", 1), song("A", "z", 3), song("c", "Y", 2))
        assertEquals("Acb", songs.sorted(Sort.NEWEST).joinToString("") { it.title })
        assertEquals("Abc", songs.sorted(Sort.TITLE).joinToString("") { it.title })
        assertEquals("cAb", songs.sorted(Sort.ARTIST).joinToString("") { it.title })
        assertFalse(songs === songs.sorted(Sort.TITLE))
    }
}
