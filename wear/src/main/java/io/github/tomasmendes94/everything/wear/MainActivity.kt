package io.github.tomasmendes94.everything.wear

import android.content.Intent
import android.os.Bundle
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import java.time.LocalDateTime

/** The same as the Calories tile, the way to the other screens, and how old the figures are. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            WatchTheme { Home(watchT.phone, watchT.updates, onMeals = { open(MealsActivity::class.java) }, onBills = { open(BillsActivity::class.java) }) }
        }
    }

    private fun open(screen: Class<*>) = startActivity(Intent(this, screen))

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
private fun Home(phone: Phone, updates: Updates, onMeals: () -> Unit, onBills: () -> Unit) {
    val diary by phone.diary.collectAsStateWithLifecycle()
    val updateReady by updates.ready.collectAsStateWithLifecycle()
    val now = rememberNow(diary)
    val list = rememberTransformingLazyColumnState()
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding, horizontalAlignment = Alignment.CenterHorizontally) {
            item { Kicker("Eaten today") }
            item { Text(kcal(diary.eaten(now.toLocalDate())), style = MaterialTheme.typography.numeralMedium, color = MaterialTheme.colorScheme.primary) }
            item { Small(diary.note(now.toLocalDate())) }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    diary.buttons.forEach { amount ->
                        Button(onClick = { phone.add(amount) }, Modifier.weight(1f), colors = mealColors(), contentPadding = PaddingValues(0.dp)) {
                            Text("+$amount", Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            diary.undoable(now)?.let { last -> item { CompactButton(onClick = { phone.undo(last.id) }, colors = ButtonDefaults.filledTonalButtonColors()) { Text("Undo ${last.kcal}") } } }
            item { FilledTonalButton(onClick = onMeals, Modifier.fillMaxWidth()) { Text("Saved meals") } }
            item { FilledTonalButton(onClick = onBills, Modifier.fillMaxWidth()) { Text("Budget and bills") } }
            if (updateReady) item { Button(onClick = updates::installInBackground, Modifier.fillMaxWidth()) { Text("Install the new version") } }
            val waiting = diary.waiting().size
            if (waiting > 0) item { Small("$waiting not on the phone yet") }
            diary.day?.let { item { Small("From your phone, ${DateUtils.getRelativeTimeSpanString(it.sent)}") } }
            item { Small("Version ${BuildConfig.VERSION_NAME}") }
        }
    }
}

@Composable
internal fun WatchTheme(content: @Composable () -> Unit) = MaterialTheme(
    MaterialTheme.colorScheme.copy(
        primary = Color(MINT), onPrimary = Color(INK), surfaceContainer = Color(NAVY), onSurface = Color(WHITE), onSurfaceVariant = Color(WATER),
        error = Color(BLUSH), onError = Color(INK),
    ),
) { AppScaffold { content() } }

/** Something that adds to what you ate. */
@Composable
internal fun mealColors() = ButtonDefaults.buttonColors(containerColor = Color(SAND), contentColor = Color(INK), secondaryContentColor = Color(AMBER))

/** The name of a screen. */
@Composable
internal fun Kicker(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)

/** Later than every entry in [diary], or Undo would not know the one you just made. Also read again when the screen comes back. */
@Composable
internal fun rememberNow(diary: Diary?): LocalDateTime {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    return remember(diary, state) { LocalDateTime.now() }
}

/** The end of a list. Without it the round edge cuts off the last thing in it. */
@Composable
internal fun RoundEnd() = Spacer(Modifier.height(36.dp))

@Composable
internal fun Small(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
