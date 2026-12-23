package io.github.tomasmendes94.everything.core.data

import android.content.Context
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await

/** T's data in your Google Cloud. Firestore keeps a copy on the device and syncs it by itself. */
class Cloud(context: Context) {
    init {
        connect(context)
    }

    private val db = FirebaseFirestore.getInstance()
    val account = Account(FirebaseAuth.getInstance())

    /** A module's own part of the database: `modules/<id>` and the collections under it. */
    fun module(id: String) = ModuleStore(db, account, db.document("modules/$id"))
}

typealias Fields = Map<String, Any?>

class ModuleStore internal constructor(
    private val db: FirebaseFirestore,
    private val account: Account,
    private val root: DocumentReference,
) {
    /** The module's settings, live. Null while signed out. */
    val settings: Flow<Fields?> = whileSignedIn { emit, fail ->
        root.addSnapshotListener { snapshot, error ->
            if (error != null) fail(error) else emit(snapshot?.data.orEmpty())
        }
    }

    /** Every document of [collection] by ID, live. Null while signed out. */
    fun documents(collection: String): Flow<Map<String, Fields>?> = whileSignedIn { emit, fail ->
        root.collection(collection).addSnapshotListener { snapshot, error ->
            if (error != null) fail(error) else emit(snapshot?.documents.orEmpty().associate { it.id to it.data.orEmpty() })
        }
    }

    fun saveSettings(vararg fields: Pair<String, Any?>) = root.save(fields.associate { (name, value) -> listOf(name) to value })

    /**
     * Replaces the given fields of one document and leaves its other fields alone, so two devices can
     * change different things about the same document. A null value removes the field. Each key is the
     * path to a field. Returns at once: the change shows immediately and is sent when there is a connection.
     */
    fun save(collection: String, id: String, fields: Map<List<String>, Any?>) = root.collection(collection).document(id).save(fields)

    /** Sends and fetches what is waiting. Suspends for as long as there is no connection. */
    suspend fun sync(vararg collections: String) {
        if (account.email.value == null) return
        try {
            root.get(Source.SERVER).await()
            collections.forEach { root.collection(it).get(Source.SERVER).await() }
            db.waitForPendingWrites().await()
        } catch (e: FirebaseFirestoreException) {
            Log.i(TAG, "Not synced: ${e.code}")
        }
    }

    private fun DocumentReference.save(fields: Map<List<String>, Any?>) {
        val data = HashMap<String, Any>()
        for ((path, value) in fields) {
            @Suppress("UNCHECKED_CAST")
            val parent = path.dropLast(1).fold(data) { map, name -> map.getOrPut(name) { HashMap<String, Any>() } as HashMap<String, Any> }
            parent[path.last()] = value ?: FieldValue.delete()
        }
        set(data, SetOptions.mergeFieldPaths(fields.keys.map { FieldPath.of(*it.toTypedArray()) }))
            .addOnFailureListener { Log.w(TAG, "The cloud refused a change", it) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> whileSignedIn(
        listen: (emit: (T) -> Unit, fail: (FirebaseFirestoreException) -> Unit) -> ListenerRegistration,
    ): Flow<T?> = account.email.flatMapLatest { email ->
        if (email == null) {
            flowOf(null)
        } else {
            callbackFlow {
                val registration = listen({ trySend(it) }) { error ->
                    Log.w(TAG, "Listening stopped", error)
                    if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) account.onRefused()
                }
                awaitClose { registration.remove() }
            }
        }
    }

    private companion object {
        const val TAG = "Cloud"
    }
}
