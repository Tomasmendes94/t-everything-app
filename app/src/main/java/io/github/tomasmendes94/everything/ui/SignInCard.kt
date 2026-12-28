package io.github.tomasmendes94.everything.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.data.Account
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Needed once per device. */
@Composable
fun SignInCard(account: Account) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val refused by account.refused.collectAsStateWithLifecycle()
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Sign in to see the same data on your phone and tablet. You do this once per device.")
            val problem = failure ?: "T's data is closed to this sign-in. Did you take out your other devices in Passwords? Then sign in again here. Otherwise this is not the account that T belongs to.".takeIf { refused }
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                enabled = !busy,
                onClick = {
                    scope.launch {
                        busy = true
                        failure = null
                        try {
                            account.signIn(context)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            failure = "Could not sign in: ${e.message ?: e.javaClass.simpleName}"
                        } finally {
                            busy = false
                        }
                    }
                },
            ) { Text("Sign in with Google") }
        }
    }
}
