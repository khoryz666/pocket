package io.github.khoryz666.pocket

import io.github.khoryz666.pocket.data.Library
import io.github.khoryz666.pocket.data.hex
import io.github.khoryz666.pocket.sync.Received
import io.github.khoryz666.pocket.sync.Receiver
import io.github.khoryz666.pocket.sync.SyncException
import io.github.khoryz666.pocket.sync.parseCode
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val CODE = "ABCDEFGHJKLMNPQR"

class ReceiverTest {
    @get:Rule val folder = TemporaryFolder()
    private val library by lazy { Library(folder.root, CoroutineScope(Job()), ::fakeTags).also { it.load() } }
    private val phone = Executors.newSingleThreadExecutor()

    @After fun stop() { phone.shutdownNow() }

    /** Runs the phone's side, and [computer] against it. */
    private fun sync(code: String? = CODE, computer: Computer.() -> Unit): Received? = ServerSocket(0).use { server ->
        val result = phone.submit(Callable {
            server.accept().use { Receiver(library).receive(it.getInputStream().buffered(), it.getOutputStream(), code) { _, _, _ -> } }
        })
        Socket("127.0.0.1", server.localPort).use { socket ->
            socket.soTimeout = 5000
            Computer(socket).computer()
        }
        try { result.get(5, TimeUnit.SECONDS) } catch (e: ExecutionException) { throw e.cause!! }
    }

    private class Computer(val socket: Socket) {
        val input = socket.getInputStream().bufferedReader()
        fun say(text: String) = socket.getOutputStream().write(text.toByteArray())

        /** Says hello and offers [songs], and gives back the phone's answer. */
        fun offer(vararg songs: Pair<String, String>, code: String = CODE, sum: (String) -> String = ::sha256): String {
            say("POCKET1 00\n")
            val (theirs, proof) = input.readLine().split(' ')
            assertEquals(hex(Receiver.proof(CODE, "phone", "00", theirs)), proof)
            val list = songs.joinToString(",", "[", "]") { (name, text) ->
                """{"name":"$name","size":${text.length},"modified":5,"sha256":"${sum(text)}"}"""
            }
            say("${list.toByteArray().size} ${hex(Receiver.proof(code, "songs", "00", theirs, list.toByteArray()))}\n$list")
            return input.readLine().orEmpty()
        }
    }

    private fun files() = File(folder.root, "music").list()!!.sorted()

    /** The same numbers are in the computer's test, so both sides stay in step. */
    @Test fun `proof matches the computer`() = assertEquals(
        "105705d714415c6d9289667289632d38e8ba9cd76219bf17607a633e47119f76", hex(Receiver.proof(CODE, "phone", "00", "ff")),
    )

    @Test fun `takes new songs, keeps the ones it has, and drops the ones that went away`() {
        val first = sync {
            assertEquals("""{"want":["a.mp3","b.mp3"]}""", offer("a.mp3" to "one", "b.mp3" to "two"))
            say("onetwo")
            assertEquals("""{"added":2}""", input.readLine())
        }
        assertEquals(Received(2, 0), first)
        val second = sync {
            assertEquals("""{"want":["b.mp3","c.mp3"]}""", offer("b.mp3" to "TWO", "c.mp3" to "three"))
            say("TWOthree")
            assertEquals("""{"added":2,"removed":1}""", input.readLine())
        }
        assertEquals(Received(2, 1), second)
        assertEquals(listOf("b.mp3", "c.mp3"), files())
        assertEquals("TWO", File(folder.root, "music/b.mp3").readText())
        assertEquals(Received(0, 0), sync { assertEquals("{}", offer("b.mp3" to "TWO", "c.mp3" to "three")); input.readLine() })
    }

    @Test fun `carries on after a lost connection, and removes nothing before the end`() {
        sync { offer("old.mp3" to "old"); say("old"); input.readLine() }
        assertThrows(IOException::class.java) { sync { offer("a.mp3" to "one", "b.mp3" to "two"); say("onet") } }
        assertEquals(listOf("a.mp3", "old.mp3"), files())
        sync {
            assertEquals("""{"want":["b.mp3"]}""", offer("a.mp3" to "one", "b.mp3" to "two"))
            say("two")
            input.readLine()
        }
        assertEquals(listOf("a.mp3", "b.mp3"), files())
        assertTrue(!library.incoming.exists())
    }

    @Test fun `refuses a song that was damaged on the way`() {
        assertThrows(SyncException::class.java) { sync { offer("a.mp3" to "one"); say("onX"); assertTrue("error" in input.readLine()) } }
        assertTrue(files().isEmpty())
    }

    @Test fun `an empty folder on the computer removes nothing`() {
        sync { offer("a.mp3" to "one"); say("one"); input.readLine() }
        assertThrows(SyncException::class.java) { sync { assertTrue("no songs" in offer()) } }
        assertEquals(listOf("a.mp3"), files())
    }

    @Test fun `refuses names that are paths, and bad checksums`() {
        for (name in listOf("../user.json", "a/b.mp3", ".hidden", "", "x".repeat(256))) {
            assertThrows(name, SyncException::class.java) { sync { assertTrue("error" in offer(name to "one")) } }
        }
        assertThrows(SyncException::class.java) { sync { offer("a.mp3" to "one", sum = { "../../x" }) } }
        assertTrue(files().isEmpty())
    }

    @Test fun `tells strangers nothing and takes nothing from them`() {
        assertNull(sync(code = null) { say("POCKET1 00\n"); assertEquals("UNPAIRED", input.readLine()) })
        assertNull(sync { assertEquals("", offer("a.mp3" to "one", code = "ZZZZZZZZZZZZZZZZ")) })
        assertNull(sync { say("GET / HTTP/1.1\r\n\r\n") })
        assertTrue(library.songs.value.isEmpty())
    }

    @Test fun `a code can be scanned, or typed in any way`() {
        for (text in listOf("POCKET:$CODE", "abcd-efgh-jklm-npqr", " ABCD EFGH JKLM NPQR\n")) assertEquals(CODE, parseCode(text))
        for (text in listOf("", "https://example.com", "ABCDEFGHJKLMNPQ", "ABCDEFGHJKLMNPQ0")) assertNull(parseCode(text))
    }
}

private fun sha256(text: String) = hex(MessageDigest.getInstance("SHA-256").digest(text.toByteArray()))
