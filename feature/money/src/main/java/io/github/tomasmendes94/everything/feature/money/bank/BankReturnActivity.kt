package io.github.tomasmendes94.everything.feature.money.bank

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tomasmendes94.everything.core.ui.TTheme
import io.github.tomasmendes94.everything.core.ui.lightEdgeToEdge
import io.github.tomasmendes94.everything.feature.money.MoneyHost
import kotlinx.coroutines.launch

/** Where the browser comes back after you gave permission at the bank. */
class BankReturnActivity : ComponentActivity() {
    private val model: ReturnViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        lightEdgeToEdge()
        super.onCreate(savedInstanceState)
        model.finish((application as MoneyHost).money.banks, intent.data)
        setContent {
            TTheme {
                Scaffold { insets ->
                    Column(
                        Modifier.fillMaxSize().padding(insets).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val result = model.result
                        if (result == null) {
                            CircularProgressIndicator()
                            Text("Fetching from your bank. This can take a minute.", textAlign = TextAlign.Center)
                        } else {
                            Text(result, textAlign = TextAlign.Center)
                        }
                        Button(onClick = ::openT) { Text("Open T") }
                    }
                }
            }
        }
    }

    private fun openT() {
        packageManager.getLaunchIntentForPackage(packageName)?.let(::startActivity)
        finish()
    }
}

/** Stays when the screen turns, so that the answer of the bank is used once. */
internal class ReturnViewModel : ViewModel() {
    /** Null while busy. */
    var result by mutableStateOf<String?>(null)
        private set
    private var started = false

    fun finish(banks: List<EnableBankingLink>, returned: Uri?) {
        if (started) return
        started = true
        viewModelScope.launch {
            result = try {
                if (returned == null) "Nothing came back from the bank." else connected((banks.firstOrNull { it.asked(returned) } ?: banks.first()).finish(returned))
            } catch (e: BankException) {
                e.message
            }
        }
    }
}
