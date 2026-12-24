package io.github.tomasmendes94.everything.feature.diet.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.TTheme
import io.github.tomasmendes94.everything.core.ui.lightEdgeToEdge

/** Android opens this from its own permission screen. Without it, Health Connect does not let T ask. */
class HealthPrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        lightEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            TTheme {
                Scaffold { insets ->
                    Text(
                        "T reads your steps, exercise and calories burned. It saves the totals of each day in your own " +
                            "Google Cloud, so that your other device shows them too. Once a week a summary of the last " +
                            "14 days goes to the AI in that same cloud, for a tip. T changes nothing in Health Connect.",
                        Modifier.padding(insets).padding(24.dp),
                    )
                }
            }
        }
    }
}
