package io.github.tomasmendes94.everything.feature.money.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.DangerButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.money.bank.BankException
import io.github.tomasmendes94.everything.feature.money.bank.BankLink
import io.github.tomasmendes94.everything.feature.money.bank.BankState
import io.github.tomasmendes94.everything.feature.money.domain.Account
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val syncTime = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH)

@Composable
internal fun BankSection(bank: BankLink, today: LocalDate) {
    val name = bank.account.title
    val balanceOnly = bank.account != Account.CAIXA
    val context = LocalContext.current
    val state by bank.state.collectAsStateWithLifecycle(null)
    val scope = rememberCoroutineScope()
    var confirm by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }

    fun runAction(action: suspend () -> Unit) {
        busy = true
        problem = null
        result = null
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ActivityNotFoundException) {
                problem = "Install a browser to connect $name."
            } catch (e: Exception) {
                problem = (e as? BankException)?.message ?: "Couldn’t reach $name. Try again."
            } finally {
                busy = false
            }
        }
    }

    SectionCard(name) {
        val link = state
        val connected = link as? BankState.Connected
        val expired = connected != null && today > connected.until
        when (link) {
            null -> Detail("Loading…")
            BankState.NotConnected -> {
                Text("Not connected")
                Detail("Give Enable Banking permission to read your account. T never sees your bank password.")
                if (balanceOnly) Detail("T only gets the cash balance this way. Keep adding exports for what you spent and invested.")
            }
            is BankState.Connected -> {
                if (expired) Late("Permission ended ${link.until.full()}") else Text("Connected until ${link.until.full()}")
                Detail(link.lastSync?.let { "Last sync · ${it.atZone(ZoneId.systemDefault()).format(syncTime)}" } ?: "No updates yet")
            }
        }
        (problem ?: connected?.problem)?.let { Warning(it, Tone.Bad) }
        if (busy) Detail("Please wait…")
        result?.let { Detail(it) }
        if (link != null) {
            FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(8.dp)) {
                if (connected == null || expired) {
                    SecondButton(enabled = !busy, onClick = {
                        runAction { context.startActivity(Intent(Intent.ACTION_VIEW, bank.start())) }
                    }) { Text(if (expired) "Reconnect" else "Connect $name") }
                } else {
                    SecondButton(enabled = !busy, onClick = {
                        runAction {
                            result = when (val added = bank.sync()) {
                                null, 0 -> "Up to date"
                                1 -> "1 new entry"
                                else -> "$added new entries"
                            }
                        }
                    }) { Text("Update now") }
                }
                if (connected != null) DangerButton(enabled = !busy, onClick = { confirm = true }) { Text("Disconnect") }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Disconnect $name?") },
            text = { Text(if (balanceOnly) "T will stop updating this balance. The last one stays in T." else "T will stop updating this account. Entries already in T will stay.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    runAction { bank.disconnect() }
                }) { Text("Disconnect", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { QuietButton("Cancel", { confirm = false }) },
        )
    }
}
