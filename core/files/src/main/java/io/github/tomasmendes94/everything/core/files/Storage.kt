package io.github.tomasmendes94.everything.core.files

import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageReference
import java.io.IOException

// How long one step may go on without getting anywhere. An upload is tried again later by TransferWorker.
private const val PATIENCE = 30_000L

private val storage: FirebaseStorage by lazy {
    FirebaseStorage.getInstance().also {
        connect(it)
        it.maxUploadRetryTimeMillis = PATIENCE
        it.maxDownloadRetryTimeMillis = PATIENCE
        it.maxOperationRetryTimeMillis = PATIENCE
    }
}

/** Throws when T can't use the cloud's files at all: that needs you, not another try. */
internal fun reference(path: String): StorageReference {
    if (FirebaseApp.getInstance().options.storageBucket.isNullOrEmpty()) throw IOException(NO_BUCKET)
    if (FirebaseAuth.getInstance().currentUser == null) throw IOException(SIGNED_OUT)
    return storage.getReference(path)
}
