package io.github.tomasmendes94.everything.feature.passwords.ui

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract.Document
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.Tile
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.core.vault.Saved
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.feature.passwords.backup.NotAPasswordCsvException
import io.github.tomasmendes94.everything.feature.passwords.backup.ReadCsv
import io.github.tomasmendes94.everything.feature.passwords.backup.UnreadableBackupException
import io.github.tomasmendes94.everything.feature.passwords.backup.WrongPasswordException
import io.github.tomasmendes94.everything.feature.passwords.domain.Import
import io.github.tomasmendes94.everything.feature.passwords.domain.ToCompare
import io.github.tomasmendes94.everything.feature.passwords.domain.lostByTakingTheirs
import io.github.tomasmendes94.everything.feature.passwords.domain.name
import io.github.tomasmendes94.everything.feature.passwords.domain.readKeePass
import io.github.tomasmendes94.everything.feature.passwords.domain.takeTheirs
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the import is. Only in memory. */
private class Importing : Clearable {
    var file by mutableStateOf<ByteArray?>(null)
    var password by mutableStateOf("")
    var plan by mutableStateOf<Import?>(null)
    var added by mutableStateOf<Int?>(null)
    var compare by mutableStateOf(emptyList<ToCompare>())
    var open by mutableStateOf<ToCompare?>(null)
    var busy by mutableStateOf(false)
    var problem by mutableStateOf<String?>(null)

    /** The CSV file, as long as it is still there. */
    var csv by mutableStateOf<Uri?>(null)
    var csvCanGo by mutableStateOf(false)
    var csvIsGone by mutableStateOf(false)

    /** The vault was locked: what is still being read may not come in here any more. */
    private var over = false

    override fun clear() {
        over = true
        file = null
        password = ""
        plan = null
        added = null
        compare = emptyList()
        open = null
        problem = null
        csv = null
    }

    fun opened(bytes: ByteArray) {
        if (!over) file = bytes
    }

    fun planned(new: Import) {
        file = null
        password = ""
        if (over) return
        plan = new
        compare = new.compare
    }
}

@Composable
internal fun ImportScreen(vault: Vault, onBack: () -> Unit) = Page("Import", onBack) {
    val files = LocalContext.current.contentResolver
    val scope = keptScope()
    val now = kept("importing") { Importing() }
    val logins by vault.logins.collectAsStateWithLifecycle()

    fun work(work: suspend () -> Unit) {
        now.busy = true
        now.problem = null
        scope.launch {
            try {
                work()
            } catch (_: WrongPasswordException) {
                now.problem = "That is not the password of this file."
            } catch (_: UnreadableBackupException) {
                now.problem = "T cannot read this KeePass file. It may be damaged, or need a key file."
            } catch (_: NotAPasswordCsvException) {
                now.problem = "This is not a file with passwords that T knows. T reads KeePass files (.kdbx) and CSV exports."
            } catch (_: IOException) {
                now.problem = "The file could not be read."
            } catch (_: SecurityException) {
                now.problem = "The file could not be read."
            } catch (_: IllegalArgumentException) {
                now.problem = "One of the logins is too large for T, so nothing was imported."
            }
            now.busy = false
        }
    }

    val choose = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) work {
            val bytes = files.read(uri)
            if (isKeePass(bytes)) now.opened(bytes)
            else {
                val read = withContext(Dispatchers.Default) { ReadCsv.read(bytes.inputStream()) }
                now.csv = uri
                now.csvCanGo = files.canDelete(uri)
                now.planned(
                    Import.of(
                        vault.logins.value, read.logins,
                        listOfNotNull(read.unreadableLines.takeIf { it.isNotEmpty() }?.let { "T could not read ${count(it.size, "row")}, starting at line ${it.joinToString(limit = 20)}. Add those by hand." }),
                    ),
                )
            }
        }
    }

    val plan = now.plan
    val comparing = now.open
    when {
        now.file != null -> {
            Text("This is a KeePass file. Type its password. For a backup of T, that is the master password that you had when you made it.")
            val open = {
                val file = now.file
                val password = now.password
                // A lock empties it, and a tap can come before the screen follows.
                if (file != null) work {
                    val read = withContext(Dispatchers.Default) { readKeePass(file, password) }
                    now.planned(
                        Import.of(
                            vault.logins.value, read.logins,
                            listOfNotNull(
                                read.attachmentsLeftOut.takeIf { it > 0 }?.let { "T has no place for files: ${count(it, "attachment")} stayed behind." },
                                read.withReferences.takeIf { it > 0 }?.let { "${count(it, "login")} pointed to another login. T kept that as text: look at them by hand." },
                            ),
                        ),
                    )
                }
            }
            SecretField("Password of the file", now.password, { now.password = it }, onDone = { if (!now.busy) open() })
            Problem(now.problem)
            WorkButton("Open the file", now.busy, now.password.isNotEmpty(), open)
        }
        plan == null -> {
            Text("Choose a backup of T, another KeePass file (.kdbx), or a CSV file that you exported from your browser or another password manager.")
            Detail("T first shows what is in it, and never overwrites a login by itself.")
            Problem(now.problem)
            WorkButton("Choose a file", now.busy) { choose.launch(arrayOf("*/*")) }
        }
        comparing != null -> Compare(vault, comparing, logins, ::work, now.busy, now.problem, { now.problem = it }) { settled ->
            if (settled) now.compare -= comparing
            now.open = null
            now.problem = null
        }
        else -> {
            val added = now.added
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val rows = listOf(
                    (if (added == null) "New" else "Added") to (added ?: plan.new.size),
                    "Already in your vault" to plan.alreadyThere, "Different from your vault" to plan.compare.size,
                ) + listOfNotNull(plan.twice.takeIf { it > 0 }?.let { "Twice in the file" to it })
                rows.forEachIndexed { i, (label, number) ->
                    GroupRow(groupShape(i, rows.size), onClick = null) {
                        TwoLines(label, null, maxLines = 2)
                        Text("$number", style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
            plan.leftOut.forEach { Problem(it) }
            Problem(now.problem)
            if (added == null && plan.new.isNotEmpty()) WorkButton("Import ${count(plan.new.size, "new login")}", now.busy) {
                work {
                    now.problem = vault.add(plan.new).problem()
                    if (now.problem == null) now.added = plan.new.size
                }
            }
            if (now.compare.isNotEmpty()) {
                Text("Look at these one by one", style = MaterialTheme.typography.titleMedium)
                Detail("Until you choose, your vault keeps what it has.")
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    now.compare.forEachIndexed { i, one ->
                        GroupRow(groupShape(i, now.compare.size), onClick = { now.open = one }) { TwoLines(one.theirs.name, one.theirs.username.ifEmpty { null }) }
                    }
                }
            }
        }
    }
    now.csv?.let { csv ->
        CsvWarning(now.csvCanGo) {
            scope.launch {
                val gone = withContext(Dispatchers.IO) { files.delete(csv) }
                if (gone) now.csv = null else now.csvCanGo = false
                now.csvIsGone = gone
            }
        }
    }
    if (now.csvIsGone) Detail("The CSV file is deleted. If it is also in a recycle bin, a download folder or a mail, delete it there too.")
}

@Composable
private fun CsvWarning(canGo: Boolean, onDelete: () -> Unit) = Tile(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.errorContainer) {
    Text("Delete the CSV file", style = MaterialTheme.typography.titleMedium)
    Text("A CSV file is not encrypted: anyone and any app that can open it reads all your passwords. Delete it as soon as the import is done, also where you got it from.")
    if (canGo) Button(onDelete) { Text("Delete the file") }
    else Text("T is not allowed to delete it here, so do that yourself.")
}

/** The login of the vault and the one of the file, next to each other. [onDone] with true when you chose. */
@Composable
private fun Compare(vault: Vault, one: ToCompare, logins: List<Saved>, work: (suspend () -> Unit) -> Unit, busy: Boolean, problem: String?, onProblem: (String?) -> Unit, onDone: (Boolean) -> Unit) {
    // As it is now, and not as it was when the file was read.
    val saved = logins.firstOrNull { it.id == one.id }
    val mine = saved?.versions?.singleOrNull()?.login
    Text(one.theirs.name, style = MaterialTheme.typography.titleLarge)
    if (mine == null) {
        Text(if (saved == null) "This login is not in your vault any more." else "This login has two versions in your vault. Choose one of those first, in the list of logins.")
    } else {
        SideBySide(
            listOf(
                Side("In your vault", "", mine, "Keep mine") { onDone(true) },
                Side("In the file", "", one.theirs, "Take theirs") {
                    work {
                        val failed = vault.save(saved, takeTheirs(mine, one.theirs)).problem()
                        if (failed == null) onDone(true) else onProblem(failed)
                    }
                },
            ),
            enabled = !busy,
        )
        Detail(
            "“Take theirs” takes " + (if (mine.password == one.theirs.password) "" else "the password of the file, and yours goes to “Old passwords”. It also takes ") +
                "what else only the file has, such as sites and passkeys. What only your vault has stays.",
        )
        lostByTakingTheirs(mine, one.theirs).forEach { Problem("With “Take theirs”: $it") }
    }
    Problem(problem)
    TextButton(
        onClick = {
            work {
                val failed = vault.add(listOf(one.theirs)).problem()
                if (failed == null) onDone(true) else onProblem(failed)
            }
        },
        enabled = !busy,
    ) { Text("Add as a new login") }
    Button(onClick = { onDone(false) }, enabled = !busy) { Text("Back to the list") }
}

private fun isKeePass(bytes: ByteArray) = bytes.size > 8 && bytes[0] == 0x03.toByte() && bytes[1] == 0xD9.toByte() && bytes[2] == 0xA2.toByte() && bytes[3] == 0x9A.toByte()

/** Somebody can choose a film by mistake. */
private const val MOST_BYTES = 32 * 1024 * 1024

private suspend fun ContentResolver.read(uri: Uri): ByteArray = withContext(Dispatchers.IO) {
    val stream = openInputStream(uri) ?: throw IOException()
    val bytes = ByteArrayOutputStream()
    stream.use {
        val part = ByteArray(64 * 1024)
        while (true) {
            val size = it.read(part)
            if (size < 0) break
            bytes.write(part, 0, size)
            if (bytes.size() > MOST_BYTES) throw IOException()
        }
    }
    bytes.toByteArray()
}

private suspend fun ContentResolver.canDelete(uri: Uri): Boolean = withContext(Dispatchers.IO) {
    try {
        query(uri, arrayOf(Document.COLUMN_FLAGS), null, null, null)?.use { it.moveToFirst() && it.getInt(0) and Document.FLAG_SUPPORTS_DELETE != 0 } == true
    } catch (_: Exception) { // each app with files fails in its own way
        false
    }
}
