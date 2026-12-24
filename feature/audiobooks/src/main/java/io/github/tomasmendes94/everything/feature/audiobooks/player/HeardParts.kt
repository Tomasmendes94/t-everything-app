package io.github.tomasmendes94.everything.feature.audiobooks.player

/** A part of a book, in book time. */
data class Span(val from: Long, val to: Long) {
    val length: Long get() = to - from
}

/** One time you listened without a pause or a jump: [at] is the time of day it began (epoch ms), [from] and [to] are in book time. */
data class Stretch(val at: Long, val from: Long, val to: Long) {
    val length: Long get() = to - from
}

/** Adds [span] to spans that are in order and do not touch each other, and keeps them that way. */
fun List<Span>.with(span: Span): List<Span> {
    if (span.length <= 0) return this
    val (touching, apart) = partition { it.from <= span.to && it.to >= span.from }
    val merged = Span(minOf(span.from, touching.minOfOrNull { it.from } ?: span.from), maxOf(span.to, touching.maxOfOrNull { it.to } ?: span.to))
    return (apart + merged).sortedBy { it.from }
}

/** What you skipped on the way to [until]. A few seconds that are missing are not worth going back for. */
fun List<Span>.gaps(until: Long = lastOrNull()?.to ?: 0): List<Span> {
    val starts = listOf(0L) + map { it.to }
    val ends = map { it.from } + until
    return starts.zip(ends) { from, to -> Span(from, to) }.filter { it.length >= SHORTEST_MS }
}

/** Shorter than this is not in a list. It does count as heard. */
const val SHORTEST_MS = 10_000L
