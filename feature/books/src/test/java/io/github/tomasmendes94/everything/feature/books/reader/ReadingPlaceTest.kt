package io.github.tomasmendes94.everything.feature.books.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingPlaceTest {
    private val saved = Page("saved", 0.43, "Chapter five", "five.xhtml", 0.35)
    private val written = mutableListOf<Page>()

    @Test fun `opening and immediately leaving cannot overwrite a saved place`() {
        val place = ReadingPlace(saved)
        place.save(0, true, written::add)
        assertFalse(place.shown(Page("cover", 0.0, "Cover", "cover.xhtml")))
        assertFalse(place.shown(saved.copy(locator = "top", offset = 0.0), pagesInChapter = 10))
        place.save(100, false, written::add)
        place.save(200, true, written::add)
        assertNull(place.current)
        assertTrue(written.isEmpty())
    }

    @Test fun `a chapter can fit on the first page after rotation without losing the saved anchor`() {
        val place = ReadingPlace(saved)
        assertTrue(place.shown(saved.copy(locator = "top", offset = 0.0), pagesInChapter = 1))
        assertEquals(saved, place.current)
        val next = Page("next", 0.5, "Chapter six", "six.xhtml")
        assertTrue(place.shown(next, pagesInChapter = 3))
        assertEquals(next, place.current)
    }

    @Test fun `a place in the second half of page one is on page one`() {
        val place = ReadingPlace(saved)
        assertTrue(place.shown(saved.copy(locator = "top", offset = 0.0), pagesInChapter = 2))
        assertEquals(saved, place.current)
    }

    @Test fun `an idle reader on the first page cannot overwrite a newer place on another device`() {
        val place = ReadingPlace(null)
        place.shown(pdfPage(1, 25))
        place.otherDeviceMoved()
        place.save(5000, false, written::add)
        place.save(6000, true, written::add)
        assertTrue(written.isEmpty())
        place.shown(pdfPage(2, 25))
        place.save(7000, true, written::add)
        assertEquals(listOf(pdfPage(2, 25)), written)
    }

    @Test fun `reopening after reflow keeps the original anchor until a page turn`() {
        val place = ReadingPlace(saved)
        val reflowed = saved.copy(locator = "nearby", offset = 0.32)
        assertTrue(place.shown(reflowed))
        assertFalse(place.shown(reflowed))
        place.save(0, false, written::add)
        val next = saved.copy(locator = "next", offset = 0.4)
        place.shown(next)
        place.save(2000, false, written::add)
        place.shown(reflowed)
        place.save(4000, false, written::add)
        assertEquals(listOf(saved, next, reflowed), written)
    }

    @Test fun `only the latest page is saved after two seconds and leaving flushes immediately`() {
        val place = ReadingPlace(null)
        place.shown(pdfPage(1, 25))
        place.save(100, false, written::add)
        place.shown(pdfPage(2, 25))
        place.save(500, false, written::add)
        assertEquals(1600L, place.waitMillis(500))
        place.shown(pdfPage(3, 25))
        place.save(2100, false, written::add)
        place.shown(pdfPage(4, 25))
        place.save(2200, true, written::add)
        assertEquals(listOf(1, 3, 4), written.map { pageNumber(it.locator, 25) })
    }

    @Test fun `preloaded PDF neighbours cannot replace the requested page`() {
        val place = ReadingPlace(pdfPage(12, 30))
        assertFalse(place.shown(pdfPage(1, 30)))
        assertFalse(place.shown(pdfPage(11, 30)))
        assertTrue(place.shown(pdfPage(12, 30)))
        assertTrue(place.shown(pdfPage(1, 30)))
        assertEquals(pdfPage(1, 30), place.current)
    }

    @Test fun `one based PDF pages round trip at both ends and between`() {
        for (count in listOf(1, 2, 25, 512)) {
            for (number in 1..count) {
                val page = pdfPage(number, count)
                assertEquals(number, pageAt(page.progress, count))
                assertEquals(number, pageNumber(page.locator, count))
            }
        }
        assertEquals(1, pageAt(-0.02, 10))
        assertEquals(10, pageAt(1.02, 10))
        assertThrows(IllegalArgumentException::class.java) { pageNumber("""{"page":0}""", 10) }
        assertThrows(IllegalArgumentException::class.java) { pageNumber("""{"page":11}""", 10) }
    }

    @Test fun `percentages round to the nearest whole number`() {
        assertEquals("0%", percent(0.0))
        assertEquals("43%", percent(0.426))
        assertEquals("100%", percent(1.0))
    }
}
