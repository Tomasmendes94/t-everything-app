package io.github.tomasmendes94.everything.feature.audiobooks.player

import io.github.tomasmendes94.everything.feature.audiobooks.library.Audiobook
import io.github.tomasmendes94.everything.feature.audiobooks.library.Chapter
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Where the player is, in book time. A file can turn out longer than the library measured; the next file still begins where it begins. */
fun Audiobook.placed(file: Int, ms: Long): Long = files[file].let { bookMs(file, ms.coerceIn(0, it.durationMs)) }

/** What you can jump between: the chapters, or else the files. Empty when there is only one. */
fun Audiobook.parts(): List<Chapter> = when {
    chapters.size > 1 -> chapters
    files.size > 1 -> files.mapIndexed { index, file -> Chapter(file.title ?: "Part ${index + 1}", bookMs(index, 0)) }
    else -> emptyList()
}

fun List<Chapter>.indexAt(bookMs: Long): Int = indexOfLast { it.startMs <= bookMs }

/** The start of this chapter, or of the one before when you are only just in it. */
fun List<Chapter>.previousFrom(bookMs: Long): Long = lastOrNull { it.startMs <= bookMs - 5_000 }?.startMs ?: 0

fun List<Chapter>.nextFrom(bookMs: Long): Long? = firstOrNull { it.startMs > bookMs }?.startMs

/** How much of the book you heard, from 0 to 1. */
fun Audiobook.heardShare(progress: BookProgress): Float =
    if (durationMs == 0L) 0f else (progress.heardNow.sumOf { it.length }.toFloat() / durationMs).coerceIn(0f, 1f)

/** The current book first, then what you played last, then what you never played. What you finished is at the end. */
fun List<Audiobook>.inOrder(progress: Map<String, BookProgress>, current: String?): List<Audiobook> = sortedWith(
    compareBy<Audiobook> { it.id != current }
        .thenBy { progress[it.id]?.finished == true }
        .thenByDescending { progress[it.id]?.playedAt ?: 0L }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
)

/** The books that have every word of [query] in the title, the author, or the names of the files and their folders. */
fun List<Audiobook>.matching(query: String): List<Audiobook> {
    val words = plain(query).split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return this
    return filter { book ->
        val text = plain((listOfNotNull(book.title, book.author) + book.files.map { it.path.substringBeforeLast('.') }).joinToString(" "))
        words.all { it in text }
    }
}

private val marks = Regex("\\p{M}+")

/** Without capitals and accents: "eca" finds "Eça". */
private fun plain(text: String) = marks.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase()

/** The book you played last and did not finish. */
fun List<Audiobook>.lastPlayed(progress: Map<String, BookProgress>): Audiobook? =
    filter { progress[it.id]?.run { playedAt > 0 && !finished } == true }.maxByOrNull { progress.getValue(it.id).playedAt }

/** "3:12:40", or "12:40" in the first hour. */
fun clock(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    val rest = "%02d".format(Locale.ROOT, seconds % 60)
    return if (seconds < 3600) "${seconds / 60}:$rest" else "${seconds / 3600}:${"%02d".format(Locale.ROOT, seconds / 60 % 60)}:$rest"
}

/** "4 h 10 min" */
fun spoken(ms: Long): String {
    val minutes = ms / 60_000
    return when {
        minutes < 1 -> "${ms / 1000} s"
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0L -> "${minutes / 60} h"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
}

/** How long it still takes you, at the speed of this book. */
fun Audiobook.leftText(progress: BookProgress): String =
    if (progress.finished) "Finished" else spoken(((durationMs - progress.positionMs).coerceAtLeast(0) / progress.speed).toLong()) + " left"

/** "17:30 of 50:00", or how long a book is that you are not in. */
fun Audiobook.placeText(progress: BookProgress): String = when {
    progress.finished -> "Finished · ${spoken(durationMs)}"
    !progress.started -> "Not started · ${spoken(durationMs)}"
    else -> "${clock(progress.positionMs)} of ${clock(durationMs)}"
}

/** "Chapter 2 · 17:30 of 50:00" */
fun Audiobook.chapterAndPlace(progress: BookProgress): String = listOfNotNull(chapterNow(progress), placeText(progress)).joinToString(" · ")

/** The chapter you are in, or null when you are in none. */
fun Audiobook.chapterNow(progress: BookProgress): String? =
    if (progress.finished || !progress.started) null else parts().let { it.getOrNull(it.indexAt(progress.positionMs)) }?.title

/** "Chapter 2 of 5", or "The crossing · 2 of 5" */
fun List<Chapter>.partOfAll(bookMs: Long): String? = getOrNull(indexAt(bookMs))?.let {
    val number = indexOf(it) + 1
    if (it.title == "Chapter $number" || it.title == "Part $number") "${it.title} of $size" else "${it.title} · $number of $size"
}

private val BookProgress.started get() = playedAt > 0 || positionMs > 0

fun speedText(speed: Float): String = "%.2f".format(Locale.ROOT, speed).trimEnd('0').trimEnd('.') + "×"

/** "Today 21:40" */
fun dayAndTime(epochMs: Long, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): String {
    val at = Instant.ofEpochMilli(epochMs).atZone(zone)
    val day = when (at.toLocalDate()) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> at.format(DateTimeFormatter.ofPattern(if (at.year == today.year) "d MMM" else "d MMM yyyy", Locale.ENGLISH))
    }
    return "$day ${at.format(DateTimeFormatter.ofPattern("HH:mm"))}"
}
