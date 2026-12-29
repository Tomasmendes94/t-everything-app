package io.github.tomasmendes94.everything.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard

/** What is left to spend, and the bills of the next two weeks. */
class BillsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { WatchTheme(Color(0xFF7FE0CE), Color(0xFF00382F)) { Bills(watchT.phone) } }
    }

    override fun onStart() {
        super.onStart()
        watchT.phone.askForNews()
    }
}

@Composable
private fun Bills(phone: Phone) {
    val money by phone.money.collectAsStateWithLifecycle()
    val texts = budgetText(money, rememberNow(null).toLocalDate())
    val list = rememberTransformingLazyColumnState()
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding, horizontalAlignment = Alignment.CenterHorizontally) {
            item { Text(texts.title, style = MaterialTheme.typography.titleMedium) }
            texts.amount?.let { amount ->
                item { Text(amount, style = MaterialTheme.typography.numeralMedium, color = if (texts.warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
            }
            item { Small(texts.note) }
            texts.asOf?.let { item { Small(it) } }
            // Bills keep their date, so they are right for longer than the figures.
            money?.bills?.let { bills ->
                item { Text(if (bills.isEmpty()) "No bills in the next two weeks" else "Due soon", style = MaterialTheme.typography.titleSmall) }
                items(bills) { bill ->
                    TitleCard(onClick = {}, enabled = false, title = { Text(bill.name) }, modifier = Modifier.fillMaxWidth()) {
                        Text(euros(bill.cents, whole = false))
                        Text(bill.due(), color = if (bill.overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item { RoundEnd() }
        }
    }
}
