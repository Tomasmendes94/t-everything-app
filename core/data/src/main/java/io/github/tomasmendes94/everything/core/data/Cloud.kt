package io.github.tomasmendes94.everything.core.data

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.time.LocalDate
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** T's data in your Google Cloud. Firestore keeps a copy on the device and syncs it by itself. */
class Cloud(context: Context) {
    init {
        connect(context)
    }

    private val db = FirebaseFirestore.getInstance()
    val account = Account(FirebaseAuth.getInstance())

    /** Of the Google Cloud project. It is part of the address of T's cloud function. */
    val projectNumber: String get() = checkNotNull(FirebaseApp.getInstance().options.gcmSenderId)

    /** A module's own part of the database: `modules/<id>` and the collections under it. */
    fun module(id: String) = ModuleStore(db, account, db.document("modules/$id"))
}

typealias Fields = Map<String, Any?>

/** A stretch of days, both included. */
data class Days(val from: LocalDate, val to: LocalDate)

/** The documents of a collection by ID, and how far to trust that one of them is gone. */
class Answer(
    val documents: Map<String, Fields>,
    /** False for what this device remembers, which can be old or empty. */
    val fromServer: Boolean,
    /** Documents with a change from this device that the server has not accepted yet. */
    val unsent: Set<String>,
    /** The server has not accepted everything of this device yet. Also so when it deleted a document, which is then not in [unsent]. */
    val pending: Boolean = unsent.isNotEmpty(),
)

/** A module's settings, and how far to trust that there are none. */
class SettingsAnswer(/** Null when there is no such document. */ val fields: Fields?, val fromServer: Boolean)

/** One document to [ModuleStore.save], or to delete when [fields] is null. */
class Change(val collection: String, val id: String, val fields: Map<List<String>, Any?>?)

/** What a document has to be on the server for [ModuleStore.changeNow]. */
class Expected(val collection: String, val id: String, val fields: Fields?)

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

    /** [settings], for a caller to whom it matters whether they are gone. */
    val settingsAnswers: Flow<SettingsAnswer?> = whileSignedIn { emit, fail ->
        root.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null) fail(error) else if (snapshot != null) emit(SettingsAnswer(snapshot.data, !snapshot.metadata.isFromCache))
        }
    }

    /**
     * Every document of [collection] by ID, live. Null while signed out. With [days], only the documents
     * whose field `date` (such as "2027-01-04") is in it: use that for anything that grows every day,
     * because Google counts every document that is read.
     */
    fun documents(collection: String, days: Days? = null): Flow<Map<String, Fields>?> = whileSignedIn { emit, fail ->
        query(collection, days).addSnapshotListener { snapshot, error ->
            if (error != null) fail(error) else emit(snapshot?.documents.orEmpty().associate { it.id to it.data.orEmpty() })
        }
    }

    /** [documents], for a caller that throws something away when a document is gone. */
    fun answers(collection: String): Flow<Answer?> = whileSignedIn { emit, fail ->
        root.collection(collection).addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null) {
                fail(error)
            } else if (snapshot != null) {
                emit(
                    Answer(
                        documents = snapshot.documents.associate { it.id to it.data.orEmpty() },
                        fromServer = !snapshot.metadata.isFromCache,
                        unsent = snapshot.documents.filter { it.metadata.hasPendingWrites() }.mapTo(HashSet()) { it.id },
                        pending = snapshot.metadata.hasPendingWrites(),
                    ),
                )
            }
        }
    }

    // A transaction asks the server itself. A listener or a normal question can answer with what the device last heard.

    /** The settings as the server has them now, or null when there are none. Throws [IOException] without a connection. */
    suspend fun settingsNow(): Fields? = now(root)

    /** One document, like [settingsNow]. */
    suspend fun documentNow(collection: String, id: String): Fields? = now(root.collection(collection).document(id))

    private suspend fun now(document: DocumentReference): Fields? = orIOException(10.seconds) { db.runTransaction { it.get(document).data }.await() }

    /**
     * Replaces all [settings] and makes the [changes], all or nothing, if [onlyIf] agrees with the settings that the server has, and [expected] is there.
     * Returns false if it does not. Throws [IOException] without a connection: nothing is sent later. After a lost connection it can have happened anyway.
     */
    suspend fun changeNow(settings: Fields, changes: List<Change> = emptyList(), expected: Expected? = null, onlyIf: (Fields?) -> Boolean): Boolean = orIOException {
        db.runTransaction { transaction ->
            val now = transaction.get(root).data
            when {
                // Firestore tries again by itself when it did not hear the answer to the first time.
                now == settings -> true
                !onlyIf(now) -> false
                expected != null && transaction.get(root.collection(expected.collection).document(expected.id)).data != expected.fields -> false
                else -> {
                    transaction.set(root, settings)
                    changes.forEach { change ->
                        val document = root.collection(change.collection).document(change.id)
                        if (change.fields == null) transaction.delete(document) else transaction.set(document, data(change.fields), merging(change.fields))
                    }
                    true
                }
            }
        }.await()
    }

    private suspend fun <T> orIOException(patience: Duration = 1.minutes, ask: suspend () -> T): T = try {
        withTimeout(patience) { ask() }
    } catch (_: TimeoutCancellationException) {
        throw IOException("The cloud did not answer in time")
    } catch (e: FirebaseFirestoreException) {
        throw IOException("The cloud did not answer: ${e.code}")
    }

    fun saveSettings(vararg fields: Pair<String, Any?>) = saveSettings(fields.associate { (name, value) -> listOf(name) to value })

    /** For a field within a field, as in [save]. */
    fun saveSettings(fields: Map<List<String>, Any?>) = root.save(fields)

    /**
     * Replaces the given fields of one document and leaves its other fields alone, so two devices can
     * change different things about the same document. A null value removes the field. Each key is the
     * path to a field. Returns at once: the change shows immediately and is sent when there is a connection.
     */
    fun save(collection: String, id: String, fields: Map<List<String>, Any?>) = root.collection(collection).document(id).save(fields)

    /** Works without a connection too, like [save]. */
    fun delete(collection: String, id: String) {
        root.collection(collection).document(id).delete()
            .addOnFailureListener { Log.w(TAG, "The cloud refused a change", it) }
    }

    /** Many at once: whoever is listening gets one answer and not one for each. All or none, for every [MOST_AT_ONCE] of them. */
    fun change(changes: List<Change>) = changes.chunked(MOST_AT_ONCE).forEach { some ->
        val batch = db.batch()
        some.forEach { change ->
            val document = root.collection(change.collection).document(change.id)
            if (change.fields == null) batch.delete(document) else batch.set(document, data(change.fields), merging(change.fields))
        }
        batch.commit().addOnFailureListener { Log.w(TAG, "The cloud refused a change", it) }
    }

    /** Sends and fetches what is waiting. Suspends for as long as there is no connection. [days] as in [documents]. */
    suspend fun sync(vararg collections: String, days: Days? = null) {
        if (account.email.value == null) return
        try {
            root.get(Source.SERVER).await()
            collections.forEach { query(it, days).get(Source.SERVER).await() }
            db.waitForPendingWrites().await()
        } catch (e: FirebaseFirestoreException) {
            Log.i(TAG, "Not synced: ${e.code}")
        }
    }

    private fun query(collection: String, days: Days?): Query = root.collection(collection).let {
        if (days == null) it else it.whereGreaterThanOrEqualTo("date", days.from.toString()).whereLessThanOrEqualTo("date", days.to.toString())
    }

    private fun DocumentReference.save(fields: Map<List<String>, Any?>) {
        set(data(fields), merging(fields)).addOnFailureListener { Log.w(TAG, "The cloud refused a change", it) }
    }

    private fun merging(fields: Map<List<String>, Any?>) = SetOptions.mergeFieldPaths(fields.keys.map { FieldPath.of(*it.toTypedArray()) })

    private fun data(fields: Map<List<String>, Any?>): Map<String, Any> {
        val data = HashMap<String, Any>()
        for ((path, value) in fields) {
            @Suppress("UNCHECKED_CAST")
            val parent = path.dropLast(1).fold(data) { map, name -> map.getOrPut(name) { HashMap<String, Any>() } as HashMap<String, Any> }
            parent[path.last()] = value ?: FieldValue.delete()
        }
        return data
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
        const val MOST_AT_ONCE = 500
    }
}
