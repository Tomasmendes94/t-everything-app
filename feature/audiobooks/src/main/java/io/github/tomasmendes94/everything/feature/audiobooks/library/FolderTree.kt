package io.github.tomasmendes94.everything.feature.audiobooks.library

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.Log
import java.io.IOException

/** The chosen folder cannot be reached: gone, its card taken out, or Android no longer lets T in. */
internal class NoFolderAccess(cause: Throwable? = null) : IOException(cause)

/** What the organiser may do with the folder. It has no way to delete anything. All of it throws IOException when it does not work. */
internal interface Disk {
    fun createFolder(parent: Entry, name: String): Entry

    /** Keeps its name. Fails when that name is taken there. */
    fun move(file: Entry, from: Entry, to: Entry): Entry

    fun rename(file: Entry, name: String): Entry
}

/** The chosen folder through Android's documents, which are quick only when you ask for a whole folder at once. */
internal class FolderTree(private val resolver: ContentResolver, private val tree: Uri) : Disk {
    private class Row(val id: String, val name: String, val mime: String?, val size: Long, val modified: Long)

    private fun uri(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    private fun rows(uri: Uri): List<Row>? = resolver.query(
        uri, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED), null, null, null,
    )?.use { cursor ->
        buildList { while (cursor.moveToNext()) add(Row(cursor.getString(0), cursor.getString(1).orEmpty(), cursor.getString(2), cursor.getLong(3), cursor.getLong(4))) }
    }

    /** A folder that is gone looks like an empty one, so ask for the folder itself first. */
    private fun root(): Row = try {
        rows(uri(DocumentsContract.getTreeDocumentId(tree)))?.firstOrNull()
    } catch (e: Exception) { // depends on the app that has the files
        throw NoFolderAccess(e)
    } ?: throw NoFolderAccess()

    fun name(): String = root().name

    /** Everything in the folder, itself first. Hidden files and folders are left out. */
    fun walk(): List<Entry> = buildList {
        val folders = ArrayDeque(listOf("" to root().id))
        add(Entry("", uri(folders.first().second).toString(), folder = true))
        while (folders.isNotEmpty()) {
            val (path, id) = folders.removeFirst()
            val rows = try {
                rows(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id))
            } catch (e: Exception) {
                Log.w(TAG, "Cannot read a folder", e)
                null
            } ?: if (path.isEmpty()) throw NoFolderAccess() else continue
            for (row in rows) {
                if (row.name.isEmpty() || row.name.startsWith(".")) continue
                val own = join(path, row.name)
                val folder = row.mime == Document.MIME_TYPE_DIR
                add(Entry(own, uri(row.id).toString(), folder, !folder && isAudio(row.name, row.mime), row.size, row.modified))
                if (folder) folders += own to row.id
            }
        }
    }

    override fun createFolder(parent: Entry, name: String) =
        change(parent.path) { DocumentsContract.createDocument(resolver, Uri.parse(parent.uri), Document.MIME_TYPE_DIR, name) }

    override fun move(file: Entry, from: Entry, to: Entry) =
        change(to.path) { DocumentsContract.moveDocument(resolver, Uri.parse(file.uri), Uri.parse(from.uri), Uri.parse(to.uri)) }

    override fun rename(file: Entry, name: String) =
        change(parentOf(file.path)) { DocumentsContract.renameDocument(resolver, Uri.parse(file.uri), name) }

    /** Android can choose a slightly different name than asked, so look at what it became. */
    private fun change(parent: String, action: () -> Uri?): Entry = try {
        val uri = action() ?: throw IOException("Android refused")
        val row = rows(uri)?.firstOrNull() ?: throw IOException("Gone after the change")
        val folder = row.mime == Document.MIME_TYPE_DIR
        Entry(join(parent, row.name), uri.toString(), folder, !folder && isAudio(row.name, row.mime), row.size, row.modified)
    } catch (e: IOException) {
        throw e
    } catch (e: Exception) { // a full card, a name that is taken, a folder that is read-only: every app with files has its own
        throw IOException(e)
    }
}

internal const val TAG = "Audiobooks"
