package io.github.tomasmendes94.everything.feature.books.store

import io.github.tomasmendes94.everything.core.data.Answer
import io.github.tomasmendes94.everything.core.data.Fields
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SyncedTest {
    private val book = SyncedBook.fields(BookDetails(BookFormat.EPUB, "Emma", null, null), 123, "emma.epub", "Phone", 7)

    private fun answer(vararg documents: Pair<String, Fields>, fromServer: Boolean = true, unsent: Set<String> = emptySet()) =
        Answer(mapOf(*documents), fromServer, unsent)

    @Test
    fun `only the server can say that a book was deleted`() {
        assertEquals(setOf("a"), deletedBooks(setOf("a", "b"), answer("b" to book)))
        assertEquals(emptySet<String>(), deletedBooks(setOf("a", "b"), answer(fromServer = false)))
    }

    @Test
    fun `a place saved after the deletion does not bring a book back`() {
        val rest = mapOf("places" to mapOf("tablet" to mapOf("at" to 1L)))
        assertNull(SyncedBook.from(rest))
        assertEquals(setOf("a"), deletedBooks(setOf("a"), answer("a" to rest)))
    }

    @Test
    fun `a book this version can't read is not a deleted one`() {
        val newer = book + ("format" to "AUDIO")
        assertNull(SyncedBook.from(newer))
        assertEquals(emptySet<String>(), deletedBooks(setOf("a"), answer("a" to newer)))
    }

    @Test
    fun `a book counts as known once the server has accepted it`() {
        assertEquals(setOf("b"), confirmedBooks(answer("a" to book, "b" to book, unsent = setOf("a"))))
        assertEquals(emptySet<String>(), confirmedBooks(answer("a" to book, fromServer = false)))
    }

    @Test
    fun `a new book is read back, and is not in the cloud yet`() {
        val read = checkNotNull(SyncedBook.from(book))
        assertEquals("Emma", read.title)
        assertNull(read.author)
        assertEquals(BookFormat.EPUB, read.format)
        assertEquals(123L, read.size)
        assertEquals("Phone", read.from)
        assertFalse(read.fileInCloud)
        assertEquals(emptyList<SavedPlace>(), read.places)
    }
}
