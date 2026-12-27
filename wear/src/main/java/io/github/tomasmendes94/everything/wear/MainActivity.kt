package io.github.tomasmendes94.everything.wear

import android.os.Bundle
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import java.time.LocalDateTime

/** The same as the tile, and how old the figures are. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(MaterialTheme.colorScheme.copy(primary = Color(0xFFFFB596), onPrimary = Color(0xFF4A1700))) {
                AppScaffold { Home(watchT.phone, watchT.updates) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        watchT.updates.onScreen = true
        watchT.updates.look()
        watchT.phone.askForNews()
    }

    override fun onStop() {
        super.onStop()
        watchT.updates.onScreen = false
    }
}

@Composable
private fun Home(phone: Phone, updates: Updates) {
    val diary by phone.diary.collectAsStateWithLifecycle()
    val updateReady by updates.ready.collectAsStateWithLifecycle()
    val now = LocalDateTime.now()
    val list = rememberTransformingLazyColumnState()
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding, horizontalAlignment = Alignment.CenterHorizontally) {
            item { Text("Eaten today", style = MaterialTheme.typography.titleMedium) }
            item { Text(kcal(diary.eaten(now.toLocalDate())), style = MaterialTheme.typography.numeralMedium, color = MaterialTheme.colorScheme.primary) }
            item { Small(diary.note(now.toLocalDate())) }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    diary.buttons.forEach { amount ->
                        Button(onClick = { phone.add(amount) }, Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) {
                            Text("+$amount", Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            diary.undoable(now)?.let { last -> item { CompactButton(onClick = { phone.undo(last.id) }, colors = ButtonDefaults.filledTonalButtonColors()) { Text("Undo ${last.kcal}") } } }
            if (updateReady) item { Button(onClick = updates::installInBackground, Modifier.fillMaxWidth()) { Text("Install the new version") } }
            val waiting = diary.waiting().size
            if (waiting > 0) item { Small("$waiting not on the phone yet") }
            diary.day?.let { item { Small("From your phone, ${DateUtils.getRelativeTimeSpanString(it.sent)}") } }
            item { Small("Version ${BuildConfig.VERSION_NAME}") }
        }
    }
}

@Composable
private fun Small(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
