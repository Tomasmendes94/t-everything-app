package io.github.tomasmendes94.everything.feature.books.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream

class LocalBooksTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `a new file is unsent until it is said to be sent`() {
        val books = LocalBooks(folder.newFolder("books"))
        books.put("a", BookFormat.PDF, folder.newFile("x.pdf").apply { writeText("pdf") })
        assertEquals("a.pdf", books.file("a")?.name)
        assertTrue(books.isUnsent("a"))
        books.setUnsent("a", false)
        assertFalse(books.isUnsent("a"))
    }

    @Test
    fun `deleting the file keeps the cover, and deleting all leaves other books alone`() {
        val books = LocalBooks(folder.newFolder("books"))
        for (id in listOf("a", "ab")) {
            books.put(id, BookFormat.EPUB, folder.newFile("$id.epub"))
            books.coverPath(id).writeText("jpg")
        }
        books.deleteFile("a")
        assertNull(books.file("a"))
        assertTrue(books.cover("a") != null)
        books.deleteAll("a")
        assertNull(books.cover("a"))
        assertFalse(books.isUnsent("a"))
        assertTrue(books.file("ab") != null && books.cover("ab") != null && books.isUnsent("ab"))
    }

    @Test
    fun `copies all of it and gives the SHA-256`() {
        val to = ByteArrayOutputStream()
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", copyAndHash("abc".byteInputStream(), to))
        assertEquals("abc", to.toString())
        val large = ByteArray(200_000) { it.toByte() }
        assertTrue(large.contentEquals(ByteArrayOutputStream().also { copyAndHash(large.inputStream(), it) }.toByteArray()))
    }
}
