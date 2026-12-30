package io.github.tomasmendes94.everything.feature.money.ui

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TTheme
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.lightEdgeToEdge
import io.github.tomasmendes94.everything.feature.money.MoneyHost
import io.github.tomasmendes94.everything.feature.money.data.ImportException
import io.github.tomasmendes94.everything.feature.money.data.Imported
import io.github.tomasmendes94.everything.feature.money.data.Money
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val UNREADABLE = "T couldn’t read this file. Try sharing the CSV export again."

class ImportActivity : ComponentActivity() {
    private val importer by viewModels<ExportImport>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lightEdgeToEdge()
        // The ViewModel owns both the in-flight read and its result across a rotation.
        if (importer.status == null) {
            val uri = intent.data ?: IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            importer.read((application as MoneyHost).money.money, uri)
        }
        setContent {
            TTheme {
                TScreen("Add export", onBack = ::finish) {
                    SheetColumn {
                        importer.status?.let { status ->
                            ImportResult(status)
                            if (status !is ImportStatus.Reading) {
                                PrimaryButton(onClick = {
                                    packageManager.getLaunchIntentForPackage(packageName)?.let {
                                        startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                    finish()
                                }) { Text("Open T") }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal sealed interface ImportStatus {
    data object Reading : ImportStatus
    data class Done(val result: Imported) : ImportStatus
    data class Problem(val message: String) : ImportStatus
}

internal class ExportImport : ViewModel() {
    var status by mutableStateOf<ImportStatus?>(null)
        private set

    fun clear() { status = null }

    fun read(money: Money, uri: Uri?) {
        if (status is ImportStatus.Reading) return
        // A file path from another app could point at T’s private files.
        if (uri == null || uri.scheme != ContentResolver.SCHEME_CONTENT) {
            status = ImportStatus.Problem(UNREADABLE)
            return
        }
        status = ImportStatus.Reading
        viewModelScope.launch {
            status = try {
                ImportStatus.Done(money.import(uri))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ImportStatus.Problem((e as? ImportException)?.message ?: UNREADABLE)
            }
        }
    }
}

@Composable
internal fun ImportSheet(status: ImportStatus, onClose: () -> Unit) {
    if (status is ImportStatus.Reading) {
        AlertDialog(
            onDismissRequest = {}, text = { ImportResult(status) }, confirmButton = {},
        )
        return
    }
    MoneySheet(onDismiss = onClose) {
        ImportResult(status)
        PrimaryButton(onClick = onClose) { Text("Done") }
    }
}

@Composable
private fun ImportResult(status: ImportStatus) {
    when (status) {
        ImportStatus.Reading -> Text("Reading export…")
        is ImportStatus.Problem -> Warning(status.message, Tone.Bad)
        is ImportStatus.Done -> with(status.result) {
            Text(account.title, style = MaterialTheme.typography.headlineSmall)
            Detail("${from.full()} – ${to.full()}")
            Text("$added new, $known ${if (known == 1) "was" else "were"} already in T", style = MaterialTheme.typography.titleMedium)
            balance?.let { Text("Balance on ${it.date.full()} · ${it.cents.euros()}") }
            gapCents?.let { Warning("Difference from the bank’s balance: ${it.euros()}. Check for missing or duplicate entries.") }
            if (notRead.isNotEmpty()) {
                Warning("Lines T couldn’t read: ${notRead.size}. These are missing from the figures.")
                Column {
                    notRead.forEach {
                        Rule()
                        Box(Modifier.padding(vertical = 8.dp)) { Detail(it) }
                    }
                }
            }
        }
    }
}
