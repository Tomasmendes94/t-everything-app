package io.github.tomasmendes94.everything.core.files

import com.google.firebase.storage.StorageException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileNotFoundException

class ErrorsTest {
    @Test
    fun `a lost connection is tried again, a refusal is not`() {
        assertTrue(canPass(StorageException.ERROR_RETRY_LIMIT_EXCEEDED))
        assertTrue(canPass(StorageException.ERROR_UNKNOWN))
        assertFalse(canPass(StorageException.ERROR_NOT_AUTHORIZED))
        assertFalse(canPass(StorageException.ERROR_NOT_AUTHENTICATED))
        assertFalse(canPass(StorageException.ERROR_BUCKET_NOT_FOUND))
        assertFalse(canPass(StorageException.ERROR_QUOTA_EXCEEDED))
    }

    @Test
    fun `errors can be shown, and a missing file can be told apart`() {
        assertTrue(readable(StorageException.ERROR_OBJECT_NOT_FOUND) is FileNotFoundException)
        assertFalse(readable(StorageException.ERROR_RETRY_LIMIT_EXCEEDED) is FileNotFoundException)
        assertEquals(NO_BUCKET, readable(StorageException.ERROR_BUCKET_NOT_FOUND).message)
        val cause = IllegalStateException()
        assertEquals(cause, readable(StorageException.ERROR_OBJECT_NOT_FOUND, cause).cause)
    }

    @Test
    fun `progress is between 0 and 1, and unknown without a size`() {
        assertEquals(0.5f, fraction(50, 100)!!, 0f)
        assertEquals(1f, fraction(110, 100)!!, 0f)
        assertNull(fraction(50, -1))
        assertNull(fraction(0, 0))
    }
}
