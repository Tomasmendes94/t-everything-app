package io.github.tomasmendes94.everything.core.reminders

import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.IntentCompat
import io.github.tomasmendes94.everything.core.ui.TTheme
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.ui.TintedPage
import io.github.tomasmendes94.everything.core.ui.lightEdgeToEdge

/** What a locked phone shows while an alarm rings. The sound belongs to the notification, so it stops with it. */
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
        NotificationManagerCompat.from(this).cancel(intent.getStringExtra(Notifier.TAG), 0)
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
private fun Alarm(title: String, text: String, onStop: () -> Unit, onOpen: () -> Unit) = TintedPage(Tint.Alerts) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.weight(1f).widthIn(max = 560.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        ) {
            Icon(painterResource(R.drawable.ic_notification), contentDescription = null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.error)
            Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
        Button(onStop, Modifier.widthIn(max = 560.dp).fillMaxWidth().height(64.dp)) { Text("Stop", style = MaterialTheme.typography.titleLarge) }
        TextButton(onOpen, Modifier.padding(top = 8.dp)) { Text("Open T") }
    }
}
