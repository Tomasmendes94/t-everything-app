package io.github.tomasmendes94.everything.feature.audiobooks.player

import io.github.tomasmendes94.everything.feature.audiobooks.library.AudioFile
import io.github.tomasmendes94.everything.feature.audiobooks.library.Audiobook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SEC = 1_000L
private const val MIN = 60 * SEC
private const val HOUR = 60 * MIN

internal fun book(id: String = "a", vararg minutes: Long = longArrayOf(60, 60, 60)) =
    Audiobook(id, id, null, minutes.mapIndexed { index, it -> AudioFile("$id/$index.mp3", "uri$index", 1, it * MIN, null) }, emptyList(), null)

/** Does to the progress what Player does with what ExoPlayer reports: a report every second, and places in a file. */
private class Listener(val book: Audiobook = book(), var progress: BookProgress = BookProgress()) {
    var now = 1_000_000_000L
    private var at = progress.positionMs

    fun play() = also { progress = progress.played(at, now) }

    fun listen(bookMs: Long) = also {
        val end = at + bookMs
        while (at < end) {
            val step = minOf((SEC * progress.speed).toLong(), end - at)
            at += step
            now += (step / progress.speed).toLong()
            val place = book.placeAt(at)
            progress = progress.reached(book.placed(place.file, place.ms), now)
        }
    }

    fun pause() = also { progress = progress.paused(at, now) }

    fun jump(to: Long, byYou: Boolean = true) = also {
        progress = progress.jumped(at, to, now, byYou)
        at = to
    }

    fun wait(ms: Long) = also { now += ms }

    fun speed(speed: Float) = also { progress = progress.copy(speed = speed) }

    val parts get() = progress.stretches.map { Span(it.from, it.to) }
}

class BookProgressTest {
    @Test
    fun aStretchRunsFromPlayToPause() {
        val listener = Listener().play().listen(5 * MIN).pause()
        assertEquals(listOf(Span(0, 5 * MIN)), listener.progress.heard)
        assertEquals(listOf(Stretch(1_000_000_000L, 0, 5 * MIN)), listener.progress.stretches)
        assertEquals(5 * MIN, listener.progress.positionMs)
        assertNull(listener.progress.running)
    }

    @Test
    fun theSpeedMakesNoDifferenceToWhatYouHeard() {
        val slow = Listener().speed(0.8f).play().listen(10 * MIN).pause()
        val fast = Listener().speed(3f).play().listen(10 * MIN).pause()
        assertEquals(slow.progress.heard, fast.progress.heard)
        assertEquals(slow.parts, fast.parts)
        assertEquals(10 * MIN, fast.progress.heard.single().length)
    }

    @Test
    fun anotherSpeedDoesNotEndAStretch() {
        val listener = Listener().play().listen(MIN).speed(2f).listen(MIN).speed(1.35f).listen(MIN).pause()
        assertEquals(listOf(Span(0, 3 * MIN)), listener.parts)
    }

    @Test
    fun theNextFileDoesNotEndAStretch() {
        val listener = Listener().jump(59 * MIN).play().listen(62 * MIN).pause()
        assertEquals(listOf(Span(59 * MIN, 121 * MIN)), listener.parts)
        assertEquals(listOf(Span(59 * MIN, 121 * MIN)), listener.progress.heard)
    }

    @Test
    fun aFileThatIsLongerThanMeasuredDoesNotRunIntoTheNext() {
        val book = book()
        assertEquals(HOUR, book.placed(0, HOUR + 5 * SEC))
        val progress = BookProgress(positionMs = HOUR - SEC).played(HOUR - SEC, 0).reached(book.placed(0, HOUR + 5 * SEC), 1).reached(book.placed(1, 0), 2).reached(book.placed(1, 20 * SEC), 3).paused(book.placed(1, 20 * SEC), 4)
        assertEquals(listOf(Span(HOUR - SEC, HOUR + 20 * SEC)), progress.heard)
    }

    @Test
    fun aJumpWhilePlayingEndsOneStretchAndStartsAnother() {
        val listener = Listener().play().listen(MIN).jump(2 * HOUR).listen(2 * MIN).pause()
        assertEquals(listOf(Span(0, MIN), Span(2 * HOUR, 2 * HOUR + 2 * MIN)), listener.parts)
        assertEquals(listener.parts, listener.progress.heard)
    }

    @Test
    fun aJumpWhilePausedIsNotHeard() {
        val listener = Listener().play().listen(MIN).pause().jump(HOUR).jump(2 * HOUR)
        assertEquals(listOf(Span(0, MIN)), listener.progress.heard)
        assertEquals(2 * HOUR, listener.progress.positionMs)
        assertNull(listener.progress.running)
        listener.play().listen(MIN).pause()
        assertEquals(listOf(Span(0, MIN), Span(2 * HOUR, 2 * HOUR + MIN)), listener.progress.heard)
    }

    @Test
    fun hearingItAgainCountsOnceButIsAnotherStretch() {
        val listener = Listener().play().listen(10 * MIN).jump(5 * MIN).listen(10 * MIN).pause()
        assertEquals(listOf(Span(0, 15 * MIN)), listener.progress.heard)
        assertEquals(listOf(Span(0, 10 * MIN), Span(5 * MIN, 15 * MIN)), listener.parts)
    }

    @Test
    fun aFewSecondsCountButAreNotListed() {
        val listener = Listener().play().listen(9 * SEC).pause()
        assertEquals(listOf(Span(0, 9 * SEC)), listener.progress.heard)
        assertTrue(listener.progress.stretches.isEmpty())
    }

    @Test
    fun keepsTheLast200Stretches() {
        val listener = Listener(book("a", 6000))
        repeat(205) { listener.play().listen(MIN).pause() }
        assertEquals(200, listener.progress.stretches.size)
        assertEquals(5 * MIN, listener.progress.stretches.first().from)
        assertEquals(listOf(Span(0, 205 * MIN)), listener.progress.heard)
    }

    @Test
    fun whatIsRunningCountsRightAway() {
        val listener = Listener().play().listen(MIN)
        assertEquals(listOf(Span(0, MIN)), listener.progress.heardNow)
    }

    @Test
    fun pausingOrPlayingTwiceChangesNothing() {
        val listener = Listener().play().listen(MIN).play().listen(MIN).pause()
        val once = listener.progress
        assertEquals(once, listener.pause().progress)
        assertEquals(listOf(Span(0, 2 * MIN)), listener.parts)
    }

    @Test
    fun afterTheEndItStartsAtTheBeginning() {
        val listener = Listener().jump(3 * HOUR - MIN).play().listen(MIN)
        val ended = listener.progress.ended(3 * HOUR, listener.now)
        assertTrue(ended.finished)
        assertEquals(3 * HOUR, ended.positionMs)
        assertEquals(listOf(Span(3 * HOUR - MIN, 3 * HOUR)), ended.heard)
        assertEquals(0, ended.resumeAt(listener.now))
        val again = ended.jumped(3 * HOUR, 0, listener.now, byYou = false).played(0, listener.now)
        assertFalse(again.finished)
        assertEquals(0, again.positionMs)
    }

    @Test
    fun aLongPauseGoesBackALittle() {
        val listener = Listener().play().listen(5 * MIN).pause()
        assertEquals(5 * MIN, listener.progress.resumeAt(listener.now + 9 * MIN))
        assertEquals(5 * MIN - 10 * SEC, listener.progress.resumeAt(listener.now + 10 * MIN))
    }

    @Test
    fun aLongPauseDoesNotGoBackFromAPlaceYouChose() {
        val listener = Listener().play().listen(5 * MIN).pause().wait(HOUR).jump(HOUR)
        assertEquals(HOUR, listener.progress.resumeAt(listener.now))
        val short = Listener().jump(HOUR).play().listen(4 * SEC).pause()
        assertEquals(HOUR, short.progress.resumeAt(short.now + HOUR))
    }

    // Back to where you were.

    @Test
    fun aJumpCanBeUndone() {
        val listener = Listener().play().listen(12 * MIN).jump(2 * HOUR)
        assertEquals(12 * MIN, listener.progress.jump?.origin)
        listener.pause().jump(5 * MIN)
        assertEquals(12 * MIN, listener.progress.jump?.origin)
    }

    @Test
    fun aJumpWhilePausedCanBeUndone() {
        assertEquals(MIN, Listener().play().listen(MIN).pause().wait(HOUR).jump(HOUR).progress.jump?.origin)
    }

    @Test
    fun aFewSecondsOrTheAppItselfIsNoJump() {
        assertNull(Listener().play().listen(MIN).jump(MIN + 3 * SEC).progress.jump)
        assertNull(Listener().play().listen(MIN).jump(HOUR, byYou = false).progress.jump)
    }

    @Test
    fun quickSkipsAreOneJump() {
        val listener = Listener().play().listen(10 * MIN)
        repeat(4) { listener.jump(listener.progress.positionMs + 30 * SEC).wait(SEC) }
        assertEquals(10 * MIN, listener.progress.jump?.origin)
        assertEquals(12 * MIN, listener.progress.positionMs)
    }

    @Test
    fun skippingBackToWhereYouWereLeavesNothingToUndo() {
        val listener = Listener().play().listen(10 * MIN).jump(10 * MIN + 30 * SEC).jump(10 * MIN + 15 * SEC).jump(10 * MIN)
        assertNull(listener.progress.jump)
    }

    @Test
    fun aLaterSkipIsAJumpOfItsOwn() {
        val listener = Listener().play().listen(10 * MIN).jump(10 * MIN + 30 * SEC).listen(MIN).jump(12 * MIN)
        assertEquals(11 * MIN + 30 * SEC, listener.progress.jump?.origin)
    }

    @Test
    fun aSmallSkipAfterAnAccidentKeepsTheWayBack() {
        val listener = Listener().play().listen(10 * MIN).jump(2 * HOUR).listen(20 * SEC).jump(2 * HOUR + 5 * SEC)
        assertEquals(10 * MIN, listener.progress.jump?.origin)
    }

    @Test
    fun twoMinutesOfListeningForgetTheJump() {
        val listener = Listener().play().listen(MIN).jump(HOUR).listen(119 * SEC)
        assertEquals(MIN, listener.progress.jump?.origin)
        listener.pause().wait(HOUR)
        assertEquals("A pause is not listening", MIN, listener.progress.jump?.origin)
        assertNull(listener.play().listen(2 * SEC).progress.jump)
    }

    @Test
    fun theTwoMinutesAreYourTimeNotTheBooks() {
        val listener = Listener().speed(2f).play().listen(MIN).jump(HOUR).listen(3 * MIN)
        assertEquals(MIN, listener.progress.jump?.origin)
        assertNull(listener.listen(MIN + 2 * SEC).progress.jump)
    }

    // One book from several.

    @Test
    fun joiningKeepsEverythingAndThePlaceOfThePartYouPlayedLast() {
        val first = Listener(book("one", 60)).play().listen(HOUR).pause().progress.copy(finished = true)
        val second = Listener(book("two", 60)).wait(HOUR).speed(1.5f).play().listen(20 * MIN).jump(40 * MIN).pause().progress
        val joined = joinedProgress(listOf(second to HOUR, first to 0L))!!
        assertEquals(HOUR + 40 * MIN, joined.positionMs)
        assertEquals(1.5f, joined.speed)
        assertFalse(joined.finished)
        assertEquals(listOf(Span(0, HOUR + 20 * MIN)), joined.heard)
        assertEquals(listOf(Span(0, HOUR), Span(HOUR, HOUR + 20 * MIN)), joined.stretches.map { Span(it.from, it.to) })
        assertEquals(HOUR + 20 * MIN, joined.jump?.origin)
        assertEquals(second.playedAt, joined.playedAt)
    }

    @Test
    fun joiningAFinishedPartIsOnlyFinishedWhenItIsTheLast() {
        val done = BookProgress(HOUR, playedAt = 5, finished = true, heard = listOf(Span(0, HOUR)))
        assertFalse(joinedProgress(listOf(done to 0L, BookProgress() to HOUR))!!.finished)
        assertTrue(joinedProgress(listOf(BookProgress() to 0L, done to HOUR))!!.finished)
        assertNull(joinedProgress(emptyList()))
    }

    @Test
    fun joiningCountsWhatWasStillRunning() {
        val running = Listener().play().listen(5 * MIN).progress
        val joined = joinedProgress(listOf(running to HOUR))!!
        assertEquals(listOf(Span(HOUR, HOUR + 5 * MIN)), joined.heard)
        assertNull(joined.running)
    }
}
