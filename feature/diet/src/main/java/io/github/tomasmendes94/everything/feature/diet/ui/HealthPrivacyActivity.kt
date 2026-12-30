package io.github.tomasmendes94.everything.feature.diet.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TTheme
import io.github.tomasmendes94.everything.core.ui.lightEdgeToEdge

/** Android opens this from its own permission screen. Without it, Health Connect does not let T ask. */
class HealthPrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        lightEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            TTheme {
                TScreen("Your health data", onBack = ::finish) {
                    SheetColumn {
                        Text(
                            "T reads your steps, exercise and calories burned. It saves the totals of each day in your own " +
                                "Google Cloud, so that your other device shows them too. Once a week a summary of the last " +
                                "14 days goes to the AI in that same cloud, for a tip. T changes nothing in Health Connect.",
                        )
                    }
                }
            }
        }
    }
}
