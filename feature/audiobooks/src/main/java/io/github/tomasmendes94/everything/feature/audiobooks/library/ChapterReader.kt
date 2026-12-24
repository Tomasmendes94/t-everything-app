package io.github.tomasmendes94.everything.feature.audiobooks.library

import java.io.EOFException
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** Reads pieces of a file: audiobooks are hundreds of MB, and what T needs is a few KB of it. */
internal class Pieces(private val channel: FileChannel) {
    val size: Long = channel.size()

    fun read(at: Long, count: Int): ByteBuffer {
        // A broken file can claim any size. No table of chapters comes near this one.
        if (count < 0 || count > 16_000_000 || at < 0 || at + count > size) throw EOFException("$count bytes at $at of $size")
        val buffer = ByteBuffer.allocate(count)
        while (buffer.hasRemaining()) if (channel.read(buffer, at + buffer.position()) < 0) throw EOFException()
        buffer.flip()
        return buffer
    }
}

/** The chapters inside an MP4 (M4B, M4A) or an MP3. Empty when it has none, or when they cannot be read. */
internal fun readChapters(channel: FileChannel): List<Chapter> = try {
    val file = Pieces(channel)
    val start = file.read(0, 8)
    when {
        start.text(0, 3) == "ID3" -> id3Chapters(file)
        start.text(4, 4) == "ftyp" -> mp4Chapters(file)
        else -> emptyList()
    }.sortedBy { it.startMs }.mapIndexed { index, chapter -> chapter.copy(title = chapter.title.trim().ifEmpty { "Chapter ${index + 1}" }) }
} catch (_: IOException) {
    emptyList()
} catch (_: RuntimeException) { // what a ByteBuffer throws for a table that is shorter than it says
    emptyList()
}

internal fun ByteBuffer.text(at: Int, count: Int) = String(array(), at, count, Charsets.ISO_8859_1)

internal fun ByteBuffer.bytes(count: Int) = ByteArray(count).also { get(it) }
