package io.github.tomasmendes94.everything.feature.audiobooks.library

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.RandomAccessFile

class ChapterReaderTest {
    @get:Rule val folder = TemporaryFolder()

    private fun bytes(write: DataOutputStream.() -> Unit) = ByteArrayOutputStream().also { DataOutputStream(it).write() }.toByteArray()
    private fun box(type: String, vararg parts: ByteArray) = bytes {
        writeInt(8 + parts.sumOf { it.size })
        writeBytes(type)
        parts.forEach(::write)
    }
    private fun ints(vararg values: Int) = bytes { values.forEach(::writeInt) }

    private fun read(vararg parts: ByteArray): List<Chapter> {
        val file = folder.newFile()
        file.writeBytes(bytes { parts.forEach(::write) })
        return RandomAccessFile(file, "r").use { readChapters(it.channel) }
    }

    private val ftyp = box("ftyp", "M4B ".toByteArray(), ints(0))

    private fun chpl(version: Int, vararg chapters: Pair<Long, String>) = box("udta", box("chpl", bytes {
        writeInt(version shl 24)
        if (version == 1) writeInt(0)
        writeByte(chapters.size)
        chapters.forEach { (ms, title) ->
            writeLong(ms * 10_000)
            writeByte(title.toByteArray().size)
            write(title.toByteArray())
        }
    }))

    private fun sample(text: ByteArray) = bytes { writeShort(text.size); write(text); write(box("encd", ints(256))) }

    /** An audio track that points to track 2, whose samples are at [places]. Each lasts [seconds]. */
    private fun apple(samples: List<ByteArray>, seconds: List<Int>, chunks: ByteArray, perChunk: ByteArray, edits: ByteArray = ByteArray(0)): ByteArray {
        fun track(id: Int, handler: String, vararg more: ByteArray) =
            box("trak", box("tkhd", ints(0, 0, 0, id, 0)), *more.take(1).toTypedArray(), box("mdia", box("mdhd", ints(0, 0, 0, 1000, 0)), box("hdlr", ints(0, 0), handler.toByteArray(), ints(0)), *more.drop(1).toTypedArray()))
        val table = box("stbl",
            box("stts", ints(0, seconds.size), *seconds.map { ints(1, it * 1000) }.toTypedArray()),
            box("stsz", ints(0, 0, samples.size), *samples.map { ints(it.size) }.toTypedArray()), box("stsc", perChunk), chunks)
        return bytes {
            write(box("mvhd", ints(0, 0, 0, 600, 0)))
            write(track(1, "soun", box("tref", box("chap", ints(2)))))
            write(track(2, "text", edits, box("minf", table)))
        }
    }

    @Test fun `the list of Nero, before or after the audio`() {
        val chapters = listOf(Chapter("Início", 0), Chapter("Two", 61_500))
        val list = arrayOf(0L to "Início", 61_500L to "Two")
        assertEquals(chapters, read(ftyp, box("moov", chpl(1, *list)), box("mdat", ByteArray(5000))))
        assertEquals(chapters, read(ftyp, box("mdat", ByteArray(5000)), box("moov", chpl(0, *list))))
        // An mdat with a 64-bit size.
        assertEquals(chapters, read(ftyp, ints(1), "mdat".toByteArray(), bytes { writeLong(5016) }, ByteArray(5000), box("moov", chpl(1, *list))))
    }

    @Test fun `the text track of Apple, in several chunks`() {
        val samples = listOf("One".toByteArray(), "Two é".toByteArray(), byteArrayOf(-2, -1) + "Três".toByteArray(Charsets.UTF_16BE), "".toByteArray()).map(::sample)
        val start = ftyp.size + 8
        val gap = ByteArray(100)
        val audio = box("mdat", samples[0], samples[1], gap, samples[2], samples[3])
        val second = start + samples[0].size + samples[1].size + gap.size
        val expected = listOf(Chapter("One", 0), Chapter("Two é", 10_000), Chapter("Três", 30_000), Chapter("Chapter 4", 35_000))
        val seconds = listOf(10, 20, 5, 7)
        assertEquals(expected, read(ftyp, audio, box("moov", apple(samples, seconds, box("stco", ints(0, 2, start, second)), ints(0, 1, 1, 2, 1)))))
        assertEquals(expected, read(ftyp, audio, box("moov", apple(samples, seconds, box("co64", ints(0, 2, 0, start, 0, second)), ints(0, 1, 1, 2, 1)), chpl(1, 0L to "short list"))))
        val late = box("edts", box("elst", ints(0, 2, 1200, -1, 65536, 9000, 0, 65536)))
        assertEquals(listOf(2000L, 12_000L, 32_000L, 37_000L), read(ftyp, audio, box("moov", apple(samples, seconds, box("stco", ints(0, 2, start, second)), ints(0, 1, 1, 2, 1), late))).map { it.startMs })
    }

    @Test fun `a broken text track leaves the other list`() {
        val samples = listOf(sample("One".toByteArray()), sample("Two".toByteArray()))
        val moov = box("moov", apple(samples, listOf(1, 1), box("stco", ints(0, 1, 999_999)), ints(0, 1, 1, 2, 1)), chpl(1, 0L to "Nero"))
        assertEquals(listOf(Chapter("Nero", 0)), read(ftyp, moov))
    }

    @Test fun `no chapters, no audio, no file to speak of`() {
        assertEquals(emptyList<Chapter>(), read(ftyp, box("moov", box("udta"))))
        assertEquals(emptyList<Chapter>(), read(ftyp, ints(5_000_000), "moov".toByteArray()))
        assertEquals(emptyList<Chapter>(), read(ByteArray(3)))
        assertEquals(emptyList<Chapter>(), read(ByteArray(300) { it.toByte() }))
    }

    private fun sevenBits(value: Int) = (value and 0x7F) or (value and 0x3F80 shl 1) or (value and 0x1FC000 shl 2)

    private fun frame(id: String, version: Int, body: ByteArray, flags: Int = 0) = bytes {
        writeBytes(id)
        writeInt(if (version == 4) sevenBits(body.size) else body.size)
        writeShort(flags)
        write(body)
    }

    private fun chap(version: Int, start: Int, title: ByteArray?) = frame("CHAP", version, bytes {
        writeBytes("ch")
        writeByte(0)
        write(ints(start, start + 1, -1, -1))
        title?.let { write(frame("TIT2", version, it)) }
    })

    private fun tag(version: Int, flags: Int, body: ByteArray) = bytes {
        writeBytes("ID3")
        write(byteArrayOf(version.toByte(), 0, flags.toByte()))
        writeInt(sevenBits(body.size))
        write(body)
    }

    @Test fun `the chapters of an MP3`() {
        for (version in 3..4) {
            val frames = bytes {
                write(frame("APIC", version, ByteArray(20_000) { 1 }))
                write(chap(version, 90_000, byteArrayOf(1, -1, -2) + "Três".toByteArray(Charsets.UTF_16LE)))
                write(chap(version, 0, byteArrayOf(0) + "One".toByteArray()))
                write(chap(version, 120_000, null))
                write(ByteArray(500))
            }
            assertEquals(listOf(Chapter("One", 0), Chapter("Três", 90_000), Chapter("Chapter 3", 120_000)), read(tag(version, 0, frames), ByteArray(1000)))
        }
        assertEquals(emptyList<Chapter>(), read(tag(2, 0, ByteArray(50))))
    }

    @Test fun `a tag that hides what looks like audio`() {
        val frames = chap(3, 0x00FFE000, byteArrayOf(1, -1, -2) + "One".toByteArray(Charsets.UTF_16LE))
        val hidden = bytes { frames.forEach { writeByte(it.toInt()); if (it == 0xFF.toByte()) writeByte(0) } }
        assertEquals(listOf(Chapter("One", 0x00FFE000)), read(tag(3, 0x80, hidden)))
    }
}
