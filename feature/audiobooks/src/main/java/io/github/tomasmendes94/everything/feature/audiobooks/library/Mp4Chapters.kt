package io.github.tomasmendes94.everything.feature.audiobooks.library

import java.nio.ByteBuffer

/** A box of an MP4 file: a name and what is in it, which can be more boxes. */
private class Box(val type: String, val start: Long, val end: Long)

private class Mp4(private val file: Pieces) {
    /** Only looks at the headers, so stepping over the audio itself costs nothing. */
    fun boxes(from: Long, to: Long): List<Box> = buildList {
        var at = from
        while (at + 8 <= to) {
            val header = file.read(at, 8)
            var size = header.getInt(0).toLong() and 0xFFFFFFFF
            var start = at + 8
            if (size == 1L) {
                size = file.read(at + 8, 8).long
                start += 8
            } else if (size == 0L) {
                size = to - at
            }
            if (at + size < start || at + size > to) break
            add(Box(header.text(4, 4), start, at + size))
            at += size
        }
    }

    fun find(box: Box, vararg path: String): Box? =
        path.fold(box as Box?) { inside, type -> inside?.let { boxes(it.start, it.end).firstOrNull { child -> child.type == type } } }

    fun content(box: Box): ByteBuffer = file.read(box.start, (box.end - box.start).toInt())
}

/**
 * There are two ways to put chapters in an MP4, and many files have both: a list that Nero came up with (chpl, at most 255), and
 * Apple's, where a second track holds the titles as if they were subtitles.
 */
internal fun mp4Chapters(file: Pieces): List<Chapter> {
    val mp4 = Mp4(file)
    val movie = mp4.boxes(0, file.size).firstOrNull { it.type == "moov" } ?: return emptyList()
    val nero = readable { mp4.find(movie, "udta", "chpl")?.let { neroChapters(mp4.content(it)) } }
    val apple = readable { appleChapters(file, mp4, movie) }
    return if (apple.size >= nero.size) apple else nero
}

/** One of the two being broken is no reason to do without the other. */
private fun readable(read: () -> List<Chapter>?): List<Chapter> = try {
    read().orEmpty()
} catch (_: java.io.IOException) {
    emptyList()
} catch (_: RuntimeException) {
    emptyList()
}

private fun neroChapters(box: ByteBuffer): List<Chapter> {
    val version = box.int ushr 24
    if (version > 0) box.get()
    val count = if (version > 0) box.int else box.get().toInt() and 0xFF
    return List(count.coerceIn(0, 10_000)) {
        val start = box.long / 10_000 // in units of 100 ns
        Chapter(String(box.bytes(box.get().toInt() and 0xFF), Charsets.UTF_8), start)
    }
}

private fun appleChapters(file: Pieces, mp4: Mp4, movie: Box): List<Chapter> {
    val tracks = mp4.boxes(movie.start, movie.end).filter { it.type == "trak" }
    val named = tracks.firstNotNullOfOrNull { mp4.find(it, "tref", "chap") }?.let { mp4.content(it) } ?: return emptyList()
    val ids = List(named.remaining() / 4) { named.int }
    val track = tracks.firstOrNull { track ->
        val header = mp4.content(mp4.find(track, "tkhd") ?: return@firstOrNull false)
        // Pictures per chapter are a track like this one too.
        header.getInt(if (header.get(0).toInt() == 1) 20 else 12) in ids && mp4.find(track, "mdia", "hdlr")?.let { mp4.content(it).text(8, 4) } in listOf("text", "sbtl")
    } ?: return emptyList()

    val scale = timescale(mp4.content(mp4.find(track, "mdia", "mdhd")!!))
    val table = mp4.find(track, "mdia", "minf", "stbl")!!
    val starts = sampleStarts(mp4.content(mp4.find(table, "stts")!!))
    val sizes = sampleSizes(mp4.content(mp4.find(table, "stsz")!!))
    val chunks = mp4.find(table, "stco")?.let { box -> mp4.content(box).run { position(4); List(tableSize(4)) { int.toLong() and 0xFFFFFFFF } } }
        ?: mp4.content(mp4.find(table, "co64")!!).run { position(4); List(tableSize(8)) { long } }
    val places = samplePlaces(mp4.content(mp4.find(table, "stsc")!!), chunks, sizes)
    val delay = mp4.find(track, "edts", "elst")?.let { edits -> delayMs(mp4.content(edits), timescale(mp4.content(mp4.find(movie, "mvhd")!!))) } ?: 0
    return places.zip(starts).mapIndexed { index, (place, start) -> Chapter(subtitle(file.read(place, sizes[index])), delay + start * 1000 / scale) }
}

/** The number of rows, never more than fit in what is left. */
private fun ByteBuffer.tableSize(row: Int) = int.coerceIn(0, remaining() / row)

private fun timescale(header: ByteBuffer) = header.getInt(if (header.get(0).toInt() == 1) 20 else 12).toLong().coerceAtLeast(1)

/** When each sample starts, from a table of "so many samples of this length". */
private fun sampleStarts(box: ByteBuffer): List<Long> = buildList {
    box.position(4)
    var at = 0L
    repeat(box.tableSize(8)) {
        val count = box.int
        val length = box.int.toLong() and 0xFFFFFFFF
        repeat(count.coerceIn(0, 100_000 - size)) {
            add(at)
            at += length
        }
    }
}

private fun sampleSizes(box: ByteBuffer): List<Int> {
    box.position(4)
    val same = box.int
    return if (same == 0) List(box.tableSize(4)) { box.int } else List(box.int.coerceIn(0, 100_000)) { same }
}

/** Where each sample is: they lie one after the other in chunks, and the table says from which chunk on there are how many. */
private fun samplePlaces(box: ByteBuffer, chunks: List<Long>, sizes: List<Int>): List<Long> = buildList {
    box.position(4)
    val runs = List(box.tableSize(12)) { Pair(box.int, box.int).also { box.int } }
    chunks.forEachIndexed { index, chunk ->
        var at = chunk
        repeat(runs.lastOrNull { it.first <= index + 1 }?.second ?: 0) {
            if (size == sizes.size) return@buildList
            val length = sizes[size]
            add(at)
            at += length
        }
    }
}

/** A track that starts later than the audio begins with an empty edit of that length. */
private fun delayMs(box: ByteBuffer, scale: Long): Long {
    val long = box.get(0).toInt() == 1
    box.position(4)
    if (box.int < 1) return 0
    val length = if (long) box.long else box.int.toLong() and 0xFFFFFFFF
    val from = if (long) box.long else box.int.toLong()
    return if (from == -1L) length * 1000 / scale else 0
}

private fun subtitle(sample: ByteBuffer): String {
    if (sample.remaining() < 2) return ""
    val text = sample.bytes((sample.short.toInt() and 0xFFFF).coerceAtMost(sample.remaining()))
    val wide = text.size >= 2 && (text[0].toInt() and 0xFF) + (text[1].toInt() and 0xFF) == 0xFE + 0xFF
    return String(text, if (wide) Charsets.UTF_16 else Charsets.UTF_8)
}
