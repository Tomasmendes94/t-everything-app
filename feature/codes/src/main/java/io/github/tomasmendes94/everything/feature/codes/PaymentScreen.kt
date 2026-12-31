package io.github.tomasmendes94.everything.feature.codes

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.ui.DangerButton
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.Tone
import kotlinx.coroutines.launch

/** An agent asks for a code, and its message mentions money: you read the message, and give the code or not. */
@Composable
internal fun PaymentScreen(codes: CodesModule, onBack: () -> Unit) {
    val asked by codes.asked.collectAsStateWithLifecycle()
    var ended by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(Unit) {
        codes.forgetOldQuestion()
        onPauseOrDispose {}
    }
    val wide = Modifier.fillMaxWidth()

    TScreen("Code for a payment", onBack) {
        SheetColumn {
            val now = asked
            if (now == null) {
                Text(ended ?: "No agent is waiting for a code now.", style = MaterialTheme.typography.headlineSmall)
                PrimaryButton(onBack, wide) { Text("Done") }
                return@SheetColumn
            }
            fun decide(give: Boolean) {
                if (busy) return
                busy = true
                scope.launch {
                    ended = codes.decide(now, give)
                    busy = false
                }
            }
            Text("${now.source} asks for this code", style = MaterialTheme.typography.headlineSmall)
            Text("It asked for the code from “${now.service}”. With it, it can confirm what the message says.")
            SectionCard("Message from ${now.message.from}") { Text(now.message.text) }
            PrimaryButton({ decide(true) }, wide, enabled = !busy) { Text("Give the code") }
            DangerButton({ decide(false) }, wide, enabled = !busy) { Text("Refuse") }
        }
    }
}

/** On Today, while a code waits for you. */
@Composable
internal fun PaymentNote(codes: CodesModule, onOpen: () -> Unit) {
    val asked by codes.asked.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        codes.forgetOldQuestion()
        onPauseOrDispose {}
    }
    asked?.let { Note(Tone.Warn, "${it.source} asks for a code for a payment.", action = "Look", onAction = onOpen) }
}
