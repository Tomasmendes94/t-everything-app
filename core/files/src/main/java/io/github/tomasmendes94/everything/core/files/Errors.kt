package io.github.tomasmendes94.everything.core.files

import com.google.firebase.storage.StorageException
import java.io.FileNotFoundException
import java.io.IOException

internal const val NO_CONNECTION = "There is no connection. Try again when you are online."

/** A [StorageException] in words that can be shown. */
internal fun readable(code: Int, cause: Throwable? = null): IOException = when (code) {
    StorageException.ERROR_OBJECT_NOT_FOUND -> FileNotFoundException("The file is not in the cloud.").apply { initCause(cause) }
    StorageException.ERROR_BUCKET_NOT_FOUND, StorageException.ERROR_PROJECT_NOT_FOUND -> IOException(NO_BUCKET, cause)
    StorageException.ERROR_QUOTA_EXCEEDED -> IOException("The limit of T's cloud storage is reached.", cause)
    StorageException.ERROR_NOT_AUTHENTICATED -> IOException(SIGNED_OUT, cause)
    StorageException.ERROR_NOT_AUTHORIZED -> IOException("This account has no access to T's files.", cause)
    StorageException.ERROR_RETRY_LIMIT_EXCEEDED -> IOException("The connection to the cloud was lost. Try again.", cause)
    else -> IOException("The cloud did not accept the file transfer. Try again.", cause)
}

internal const val NO_BUCKET = "T's cloud has no storage for files yet."
internal const val SIGNED_OUT = "Sign in to T first."

/** Whether trying again later can help, without you doing anything. */
internal fun canPass(code: Int): Boolean = when (code) {
    StorageException.ERROR_RETRY_LIMIT_EXCEEDED, StorageException.ERROR_UNKNOWN,
    StorageException.ERROR_INVALID_CHECKSUM, StorageException.ERROR_CANCELED,
    -> true
    else -> false
}

/** Null while the size is not known. */
internal fun fraction(done: Long, total: Long): Float? = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null
