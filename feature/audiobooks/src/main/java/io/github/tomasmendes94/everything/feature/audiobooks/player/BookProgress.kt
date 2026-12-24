package io.github.tomasmendes94.everything.feature.audiobooks.player

import kotlin.math.abs

/** Where you were before a jump, so that you can go back. [landed] is where the jump took you, [at] when (epoch ms). */
data class Jump(val origin: Long, val landed: Long, val at: Long, val listenedMs: Long = 0)

/**
 * Where you are in one book and what you heard of it. All places are in book time, so the speed makes no difference.
 * Every function returns the progress after something happened. [Player] calls them, and saves the result.
 */
data class BookProgress(
    val positionMs: Long = 0,
    val speed: Float = 1f,
    /** When you last listened (epoch ms), 0 for never. */
    val playedAt: Long = 0,
    val finished: Boolean = false,
    /** In order, and they do not touch each other. Without what is [running]. */
    val heard: List<Span> = emptyList(),
    /** Oldest first. */
    val stretches: List<Stretch> = emptyList(),
    /** What you are listening to right now. It is saved too: when Android kills T, it still counts. */
    val running: Stretch? = null,
    val jump: Jump? = null,
) {
    /** Also what is [running]. */
    val heardNow: List<Span> get() = running?.let { heard.with(Span(it.from, it.to)) } ?: heard

    fun played(bookMs: Long, now: Long): BookProgress =
        if (running != null) this else copy(positionMs = bookMs, playedAt = now, finished = false, running = Stretch(now, bookMs, bookMs))

    /** The player is at [bookMs], and got there by playing. */
    fun reached(bookMs: Long, now: Long): BookProgress {
        val stretch = running ?: return this
        val listened = ((bookMs - positionMs).coerceAtLeast(0) / speed).toLong()
        return copy(
            positionMs = bookMs, playedAt = now, running = stretch.copy(to = maxOf(stretch.to, bookMs)),
            jump = jump?.copy(listenedMs = jump.listenedMs + listened)?.takeIf { it.listenedMs < FORGET_JUMP_MS },
        )
    }

    fun paused(bookMs: Long, now: Long): BookProgress = reached(bookMs, now).closed()

    /** The player went from [from] to [to] at once. Only a jump [byYou] can be undone. */
    fun jumped(from: Long, to: Long, now: Long, byYou: Boolean = true): BookProgress {
        val before = reached(from, now).closed()
        return before.copy(
            positionMs = to, finished = false,
            running = if (running != null) Stretch(now, to, to) else null,
            jump = if (byYou) nextJump(before.jump, from, to, now) else before.jump,
        )
    }

    /** The book is over, at [durationMs]. */
    fun ended(durationMs: Long, now: Long): BookProgress = paused(durationMs, now).copy(positionMs = durationMs, finished = true)

    /** After T was killed: what was running then is over. */
    fun closed(): BookProgress {
        val stretch = running ?: return this
        return copy(
            heard = heard.with(Span(stretch.from, stretch.to)),
            stretches = if (stretch.length < SHORTEST_MS) stretches else (stretches + stretch).takeLast(KEEP),
            running = null,
        )
    }

    /** Where to start when you press play: after a long pause a little before where you stopped, but not in a part you never heard. */
    fun resumeAt(now: Long): Long {
        if (finished) return 0
        val part = heardNow.firstOrNull { positionMs > it.from && positionMs <= it.to }
        return if (part == null || now - playedAt < LONG_PAUSE_MS) positionMs else maxOf(part.from, positionMs - GO_BACK_MS)
    }

    private fun nextJump(last: Jump?, from: Long, to: Long, now: Long): Jump? {
        // Several quick skips are one jump. And a small skip where a big jump took you must not cost you the place you came from.
        val same = last != null && (now - last.at < QUICK_MS || abs(to - from) < abs(last.landed - last.origin))
        val origin = if (same) last.origin else from
        return Jump(origin, to, now).takeIf { abs(to - origin) > SMALL_JUMP_MS }
    }

    companion object {
        const val KEEP = 200
        const val FORGET_JUMP_MS = 2 * 60_000L
        const val QUICK_MS = 10_000L
        const val SMALL_JUMP_MS = 5_000L
        const val LONG_PAUSE_MS = 10 * 60_000L
        const val GO_BACK_MS = 10_000L
    }
}

/** The progress of a book that was put together from [parts], each with where it now begins. The part you played last decides where you are. */
fun joinedProgress(parts: List<Pair<BookProgress, Long>>): BookProgress? {
    val moved = parts.map { (part, offset) -> part.closed().movedBy(offset) to offset }
    val (last, _) = moved.maxByOrNull { (part, _) -> part.playedAt } ?: return null
    return last.copy(
        // The end of a part in the middle is not the end of the book.
        finished = last.finished && moved.all { (part, offset) -> part === last || offset < last.positionMs },
        heard = moved.flatMap { it.first.heard }.fold(emptyList()) { all, span -> all.with(span) },
        stretches = moved.flatMap { it.first.stretches }.distinct().sortedBy { it.at }.takeLast(BookProgress.KEEP),
    )
}

private fun BookProgress.movedBy(offset: Long) = copy(
    positionMs = positionMs + offset,
    heard = heard.map { Span(it.from + offset, it.to + offset) },
    stretches = stretches.map { it.copy(from = it.from + offset, to = it.to + offset) },
    jump = jump?.let { it.copy(origin = it.origin + offset, landed = it.landed + offset) },
)
