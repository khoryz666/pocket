package io.github.khoryz666.pocket.sync

import io.github.khoryz666.pocket.data.Library
import io.github.khoryz666.pocket.data.Offer
import io.github.khoryz666.pocket.data.hex
import java.io.EOFException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A reason to stop that the person can read, on both sides. */
class SyncException(message: String) : Exception(message)

data class Received(val added: Int, val removed: Int)

@Serializable
private data class ListedSong(val name: String, val size: Long, val modified: Long, val sha256: String)

@Serializable
private data class Answer(val want: List<String> = emptyList(), val added: Int = 0, val removed: Int = 0, val error: String? = null)

/** The phone's side of the conversation that `computer/src/send.rs` describes. */
class Receiver(private val library: Library) {

    /**
     * Returns null when the other side does not know [code], which includes every stranger.
     * [progress] gets the number of the song that is arriving, how many there are, and its name.
     */
    fun receive(input: InputStream, output: OutputStream, code: String?, progress: (Int, Int, String) -> Unit): Received? {
        val hello = input.readLine(100)
        val theirs = hello.removePrefix("POCKET1 ")
        if (theirs == hello) return null
        if (code == null) {
            output.writeLine("UNPAIRED")
            return null
        }
        val ours = hex(ByteArray(16).also { SecureRandom().nextBytes(it) })
        output.writeLine("$ours ${hex(proof(code, "phone", theirs, ours))}")

        val offers = try {
            val head = input.readLine(100).split(' ')
            val length = head[0].toIntOrNull()
            if (head.size != 2 || length == null || length !in 0..MAX_LIST) return null
            val list = input.readExactly(length)
            val expected = hex(proof(code, "songs", theirs, ours, list))
            if (!MessageDigest.isEqual(expected.toByteArray(), head[1].toByteArray())) return null
            parse(list)
        } catch (_: EOFException) {
            return null // The computer saw that we have another code.
        } catch (e: SyncException) {
            output.answer(Answer(error = e.message))
            throw e
        }

        try {
            val done = receiveSongs(input, output, offers, progress)
            output.answer(Answer(added = done.added, removed = done.removed))
            return done
        } catch (e: SyncException) {
            runCatching { output.answer(Answer(error = e.message)) }
            throw e
        } finally {
            library.incoming.delete()
        }
    }

    private fun receiveSongs(input: InputStream, output: OutputStream, offers: List<Offer>, progress: (Int, Int, String) -> Unit): Received {
        val missing = library.missing(offers)
        var needed = SPARE
        for (offer in missing) {
            if (offer.size > Long.MAX_VALUE - needed) throw SyncException("The phone is full.")
            needed += offer.size
        }
        val short = needed - library.freeSpace
        if (missing.isNotEmpty() && short > 0) throw SyncException("The phone is full. Free ${short / 1_000_000 + 1} MB on it.")
        output.answer(Answer(want = missing.map { it.file }))
        try {
            missing.forEachIndexed { i, offer ->
                progress(i + 1, missing.size, offer.file)
                val sum = MessageDigest.getInstance("SHA-256")
                FileOutputStream(library.incoming).use { file ->
                    val buffer = ByteArray(1 shl 16)
                    var left = offer.size
                    while (left > 0) {
                        val n = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                        if (n < 0) throw EOFException()
                        sum.update(buffer, 0, n)
                        file.write(buffer, 0, n)
                        left -= n
                    }
                }
                if (hex(sum.digest()) != offer.sha256) throw SyncException("${offer.file} did not arrive whole.")
                library.add(offer)
                if (i % 20 == 19) library.saveSongs()
            }
        } catch (e: IOException) {
            // Keep what arrived, so the next sync carries on from here.
            runCatching { library.saveSongs() }
            throw e
        } catch (e: SyncException) {
            runCatching { library.saveSongs() }
            throw e
        }
        return Received(missing.size, library.finish(offers))
    }

    /** The names become files on this phone, so each must be a plain name. */
    private fun parse(list: ByteArray): List<Offer> {
        val songs = try {
            Json.decodeFromString<List<ListedSong>>(list.decodeToString())
        } catch (_: IllegalArgumentException) {
            throw SyncException("The computer's Pocket speaks another version. Update both.")
        }
        // An unplugged drive looks like an empty folder. Do not empty the phone for it.
        if (songs.isEmpty()) throw SyncException("The music folder on the computer has no songs. Nothing was removed here.")
        for (song in songs) {
            val plain = song.name.isNotEmpty() && !song.name.startsWith('.') && song.name.none { it == '/' || it == '\u0000' }
            if (!plain || song.name.toByteArray().size > 255 || song.size < 0 || !song.sha256.matches(checksum)) {
                throw SyncException("Cannot take a song named ${song.name.take(80)}.")
            }
        }
        return songs.distinctBy { it.name }.map { Offer(it.name, it.size, it.modified, it.sha256) }
    }

    companion object {
        /** Left free on the phone for everything else. */
        private const val SPARE = 100_000_000L
        private const val MAX_LIST = 32 shl 20
        private val checksum = Regex("[0-9a-f]{64}")

        internal fun proof(code: String, vararg parts: Any): ByteArray {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(code.toByteArray(), "HmacSHA256"))
            for (part in parts) mac.update(part as? ByteArray ?: (part as String).toByteArray())
            return mac.doFinal()
        }
    }
}

private fun OutputStream.writeLine(text: String) {
    write("$text\n".toByteArray())
    flush()
}

private fun OutputStream.answer(answer: Answer) = writeLine(Json.encodeToString(Answer.serializer(), answer))

private fun InputStream.readLine(max: Int): String {
    val line = StringBuilder()
    while (line.length < max) {
        val c = read()
        if (c < 0) throw EOFException()
        if (c == '\n'.code) return line.toString()
        line.append(c.toChar())
    }
    throw IOException("line too long")
}

private fun InputStream.readExactly(count: Int): ByteArray {
    val bytes = ByteArray(count)
    var at = 0
    while (at < count) {
        val n = read(bytes, at, count - at)
        if (n < 0) throw EOFException()
        at += n
    }
    return bytes
}

/** The 16 letters and digits of a scanned or typed code, or null when it is something else. */
fun parseCode(text: String): String? =
    text.uppercase().removePrefix("POCKET:").filterNot { it == '-' || it.isWhitespace() }
        .takeIf { it.matches(Regex("[A-HJ-NP-Z2-9]{16}")) }
