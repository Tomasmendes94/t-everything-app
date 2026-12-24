package io.github.tomasmendes94.everything.feature.audiobooks.library

import java.nio.ByteBuffer

/** The CHAP frames of the ID3v2 tag at the start of an MP3. ID3v2.2 has none. */
internal fun id3Chapters(file: Pieces): List<Chapter> {
    val header = file.read(0, 10)
    val version = header.get(3).toInt()
    val flags = header.get(5).toInt()
    if (version != 3 && version != 4) return emptyList()
    val end = 10L + sevenBits(header.getInt(6))
    // In v2.3 the whole tag is changed so that it holds nothing that looks like audio; in v2.4 that goes per frame.
    if (version == 3 && flags and 0x80 != 0) {
        val tag = synchronised(file.read(10, (end - 10).toInt()).array())
        return frames(version, if (flags and 0x40 != 0) tag.int(0) + 4L else 0, tag.size.toLong()) { at, count -> tag.copyOfRange(at.toInt(), at.toInt() + count) }
    }
    val extended = if (flags and 0x40 == 0) 0 else file.read(10, 4).int.let { if (version == 4) sevenBits(it) else it + 4 }
    return frames(version, 10L + extended, end) { at, count -> file.read(at, count).array() }
}

/** Reads the header of every frame, but only the chapters themselves: a cover can be MBs. */
private fun frames(version: Int, start: Long, end: Long, read: (at: Long, count: Int) -> ByteArray): List<Chapter> = buildList {
    var at = start
    while (at + 10 <= end) {
        val header = read(at, 10)
        val size = frameSize(version, header, 4)
        if (header[0] == 0.toByte() || size < 0 || at + 10 + size > end) break // the rest is padding
        if (String(header, 0, 4, Charsets.ISO_8859_1) == "CHAP") add(chapter(version, content(version, header[9], read(at + 10, size))))
        at += 10 + size
    }
}

private fun chapter(version: Int, frame: ByteArray): Chapter {
    val times = frame.indexOf(0) + 1 // after the ID, which only a table of contents uses
    var title = ""
    var at = times + 16
    while (at + 10 <= frame.size) {
        val size = frameSize(version, frame, at + 4)
        if (size <= 0 || at + 10 + size > frame.size) break
        if (String(frame, at, 4, Charsets.ISO_8859_1) == "TIT2") title = text(content(version, frame[at + 9], frame.copyOfRange(at + 10, at + 10 + size)))
        at += 10 + size
    }
    return Chapter(title, frame.int(times).toLong() and 0xFFFFFFFF)
}

/** In v2.4 a size has seven bits per byte. Some programs did not know, and wrote eight. */
private fun frameSize(version: Int, bytes: ByteArray, at: Int): Int {
    val plain = bytes.int(at)
    return if (version == 4 && plain and 0x80808080.toInt() == 0) sevenBits(plain) else plain
}

/** The frame as it was meant, without what v2.4 can add to it. */
private fun content(version: Int, flags: Byte, frame: ByteArray): ByteArray {
    if (version != 4) return frame
    val body = if (flags.toInt() and 1 != 0) frame.copyOfRange(4, frame.size) else frame
    return if (flags.toInt() and 2 != 0) synchronised(body) else body
}

private fun text(frame: ByteArray): String {
    val charset = when (frame[0].toInt()) {
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> Charsets.ISO_8859_1
    }
    return String(frame, 1, frame.size - 1, charset).substringBefore('\u0000')
}

private fun sevenBits(value: Int) = (value and 0x7F) or (value shr 1 and 0x3F80) or (value shr 2 and 0x1FC000) or (value shr 3 and 0xFE00000)

/** Takes out the 0 that was put after every FF. */
private fun synchronised(bytes: ByteArray) = bytes.filterIndexed { index, byte -> !(byte == 0.toByte() && index > 0 && bytes[index - 1] == 0xFF.toByte()) }.toByteArray()

private fun ByteArray.int(at: Int) = ByteBuffer.wrap(this).getInt(at)
