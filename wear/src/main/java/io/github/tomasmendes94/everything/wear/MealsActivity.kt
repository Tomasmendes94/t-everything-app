package io.github.tomasmendes94.everything.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.launch

/** All saved meals. A tap logs one. */
class MealsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { WatchTheme { Meals(watchT.phone) } }
    }

    override fun onStart() {
        super.onStart()
        watchT.phone.askForNews()
    }
}

@Composable
private fun Meals(phone: Phone) {
    val diary by phone.diary.collectAsStateWithLifecycle()
    val now = rememberNow(diary)
    val list = rememberTransformingLazyColumnState()
    val scope = rememberCoroutineScope()
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding, horizontalAlignment = Alignment.CenterHorizontally) {
            item { Text("Log a meal", style = MaterialTheme.typography.titleMedium) }
            diary.undoable(now)?.let { last ->
                item { Button(onClick = { phone.undo(last.id) }, Modifier.fillMaxWidth()) { OneLine("Undo ${last.name ?: last.kcal}") } }
            }
            val meals = diary.meals(now.hour)
            if (meals.isEmpty()) item { Small(if (diary.day == null) "Open T on your phone" else NO_MEALS) }
            items(meals) { meal ->
                FilledTonalButton(
                    onClick = {
                        phone.add(meal)
                        // Undo is there.
                        scope.launch { list.scrollToItem(0) }
                    },
                    Modifier.fillMaxWidth(),
                    secondaryLabel = { Text("${kcal(meal.kcal)} kcal") },
                    label = { OneLine(meal.name) },
                )
            }
            item { RoundEnd() }
        }
    }
}

@Composable
private fun OneLine(text: String) = Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
