package io.github.tomasmendes94.everything.core.reminders

import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.Palette
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TPage
import io.github.tomasmendes94.everything.core.ui.TTheme
import io.github.tomasmendes94.everything.core.ui.lightEdgeToEdge

/** What a locked phone shows while an alarm rings. [Ringer] makes the sound. */
class AlarmActivity : ComponentActivity() {
    private var shown by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        lightEdgeToEdge()
        super.onCreate(savedInstanceState)
        shown = intent
        setContent {
            TTheme {
                shown?.let { Alarm(it.getStringExtra(TITLE).orEmpty(), it.getStringExtra(TEXT).orEmpty(), onStop = ::stop, onOpen = ::open) }
            }
        }
    }

    /** A second alarm while the first one is still on screen. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        shown = intent
    }

    private fun stop() {
        intent.getStringExtra(Notifier.TAG)?.let(Notifier(this)::cancel)
        finish()
    }

    /** T itself is not for a locked phone, so Android asks to unlock it first. */
    private fun open() {
        val open = IntentCompat.getParcelableExtra(intent, OPEN, PendingIntent::class.java)
        getSystemService(KeyguardManager::class.java).requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    open?.send()
                    stop()
                }
            },
        )
    }

    internal companion object {
        const val TITLE = "title"
        const val TEXT = "text"
        const val OPEN = "open"
    }
}

@Composable
private fun Alarm(title: String, text: String, onStop: () -> Unit, onOpen: () -> Unit) = TPage(Palette.Blush) {
    val red = MaterialTheme.colorScheme.error
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = GUTTER, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.weight(1f).widthIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            Box(Modifier.size(84.dp).background(MaterialTheme.colorScheme.surface, CircleShape).border(2.dp, red, CircleShape), Alignment.Center) {
                TIcon(TIcons.Alarm, null, Modifier.size(40.dp), tint = red)
            }
            Text("Alarm", style = MaterialTheme.typography.titleLarge, color = red)
            Text(title, style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
            if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
        PrimaryButton(onStop, Modifier.padding(top = 16.dp).widthIn(max = 560.dp).fillMaxWidth().heightIn(min = 64.dp)) { Text("Stop", style = MaterialTheme.typography.titleLarge) }
        QuietButton("Open T", onOpen, Modifier.padding(top = 8.dp))
    }
}
