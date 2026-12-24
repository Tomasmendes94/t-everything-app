package io.github.tomasmendes94.everything.feature.books.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacesTest {
    private fun saved(device: String, at: Long, progress: Double, seen: Long = 0, locator: String = "$progress") =
        SavedPlace(Place(locator, progress, at, device, device), seen)

    @Test
    fun `a book you have not read has no place`() = assertEquals(Opening.At(null), opening(emptyList(), PHONE))

    @Test
    fun `the only place counts, whoever has it`() {
        val tablet = saved(TABLET, 10, 0.4)
        assertEquals(Opening.At(tablet.place), opening(listOf(tablet), PHONE))
        assertEquals(Opening.At(tablet.place), opening(listOf(tablet), TABLET))
    }

    @Test
    fun `the newest place opens without a question when one device knew the other`() {
        val phone = saved(PHONE, 10, 0.2)
        val tablet = saved(TABLET, 20, 0.4, seen = 10)
        assertEquals(Opening.At(tablet.place), opening(listOf(phone, tablet), PHONE))
        val on = saved(PHONE, 30, 0.1, seen = 20)
        assertEquals(Opening.At(on.place), opening(listOf(on, tablet), TABLET))
    }

    @Test
    fun `T asks when both went on without the other`() {
        // The tablet knew the phone's place of 5, but not the one of 10.
        val phone = saved(PHONE, 10, 0.2)
        val tablet = saved(TABLET, 20, 0.4, seen = 5)
        assertEquals(Opening.Ask(phone.place, tablet.place), opening(listOf(phone, tablet), PHONE))
        assertEquals(Opening.Ask(tablet.place, phone.place), opening(listOf(phone, tablet), TABLET))
    }

    @Test
    fun `nearly the same place is not worth a question`() {
        val phone = saved(PHONE, 10, 0.400)
        val tablet = saved(TABLET, 20, 0.404)
        assertEquals(Opening.At(tablet.place), opening(listOf(phone, tablet), PHONE))
    }

    @Test
    fun `the same place is not saved twice`() {
        assertNull(next(listOf(saved(PHONE, 10, 0.2, locator = "a")), "a"))
        // Opened where the tablet is, and not moved.
        assertNull(next(listOf(saved(PHONE, 10, 0.2), saved(TABLET, 20, 0.4, seen = 10, locator = "a")), "a"))
    }

    @Test
    fun `going back to your own older place is a change`() {
        val places = listOf(saved(PHONE, 10, 0.2, locator = "a"), saved(TABLET, 20, 0.4, seen = 10))
        assertEquals(20L, next(places, "a")?.seen)
    }

    @Test
    fun `an answer is saved, so T does not ask again`() {
        val tablet = saved(TABLET, 20, 0.4, locator = "there")
        val places = listOf(saved(PHONE, 10, 0.2, locator = "here"), tablet)
        for (answer in listOf("here", "there")) {
            val phone = checkNotNull(next(places, answer))
            assertEquals(Opening.At(phone.place), opening(listOf(phone, tablet), PHONE))
            assertEquals(Opening.At(phone.place), opening(listOf(phone, tablet), TABLET))
        }
    }

    @Test
    fun `a place saved later is newer, also when the other clock is ahead`() {
        val tablet = saved(TABLET, 5_000, 0.4)
        val phone = checkNotNull(next(listOf(tablet), "x", now = 1_000))
        assertTrue(phone.place.at > tablet.place.at)
        assertEquals(5_000L, phone.seen)
    }

    @Test
    fun `a place survives being written and read`() {
        val place = saved(PHONE, 10, 0.2, seen = 5)
        assertEquals(place, SavedPlace.from(PHONE, place.fields()))
        assertNull(SavedPlace.from(PHONE, mapOf("at" to 10L)))
    }

    @Test
    fun `the shelf has caught up when it has the same places or newer ones`() {
        val fetched = listOf(saved(PHONE, 10, 0.2), saved(TABLET, 20, 0.4))
        assertFalse(emptyList<SavedPlace>().include(fetched))
        assertFalse(listOf(saved(PHONE, 10, 0.2), saved(TABLET, 15, 0.3)).include(fetched))
        assertTrue(fetched.include(fetched))
        assertTrue(listOf(saved(PHONE, 10, 0.2), saved(TABLET, 25, 0.5)).include(fetched))
        assertTrue(fetched.include(emptyList()))
    }

    private fun next(places: List<SavedPlace>, locator: String, now: Long = 100) = nextPlace(places, PHONE, PHONE, locator, 0.3, now)

    private companion object {
        const val PHONE = "phone"
        const val TABLET = "tablet"
    }
}
