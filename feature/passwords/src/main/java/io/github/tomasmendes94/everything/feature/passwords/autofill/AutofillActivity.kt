package io.github.tomasmendes94.everything.feature.passwords.autofill

import android.os.Bundle
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.view.autofill.AutofillId
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import io.github.tomasmendes94.everything.core.ui.TTheme
import io.github.tomasmendes94.everything.core.ui.lightEdgeToEdge
import io.github.tomasmendes94.everything.feature.passwords.PasswordsModule
import io.github.tomasmendes94.everything.feature.passwords.ui.Page
import io.github.tomasmendes94.everything.feature.passwords.ui.kept
import io.github.tomasmendes94.everything.feature.passwords.ui.keptThroughLock
import io.github.tomasmendes94.everything.feature.passwords.ui.screenshotsAllowed

/**
 * On top of the app that asks for a login. Not exported: only the PendingIntents of [errand] open it. Android hands what it gives back to the fields of
 * that same request.
 */
class AutofillActivity : ComponentActivity() {
    private val module get() = PasswordsModule.current()
    private val back: () -> Unit = { finish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        lightEdgeToEdge()
        super.onCreate(savedInstanceState)
        // VaultGate does this too, but only once it has drawn something.
        if (!screenshotsAllowed()) window.addFlags(FLAG_SECURE)
        window.setHideOverlayWindows(true)
        val errand = Errand.valueOf(checkNotNull(intent.getStringExtra("errand")))
        val target = intent.getBundleExtra("target")?.let(Target::of)
        setContent {
            TTheme {
                if (errand == Errand.SAVE) Save()
                else checkNotNull(target).let { asked ->
                    module.Gate(back) {
                        // The phone can be turned while T saves something, and then this is another activity than the one that began. So the
                        // result waits for the one that is there. After a lock nobody finds it any more.
                        var result by kept<MutableState<List<Pair<AutofillId, String>>?>>("result") { mutableStateOf(null) }
                        val onFill = { values: List<Pair<AutofillId, String>> -> result = values }
                        LaunchedEffect(result) { result?.let(::fillIn) }
                        when (errand) {
                            Errand.CHOOSE -> Choose(asked, onFill)
                            Errand.NEW_PASSWORD -> NewPasswordScreen(module.vault, module.autofill, asked, onFill, back)
                            else -> FillOrChoose(asked, intent.getStringExtra("id"), onFill)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Choose(target: Target, onFill: (List<Pair<AutofillId, String>>) -> Unit) = ChooseScreen(module.vault, module.autofill, target, onFill, back)

    /** The login that you tapped, or after unlocking the only one that fits. Otherwise you choose. */
    @Composable
    private fun FillOrChoose(target: Target, id: String?, onFill: (List<Pair<AutofillId, String>>) -> Unit) {
        var choose by kept("choose") { mutableStateOf(false) }
        if (choose) return Choose(target, onFill)
        if (id == null) Page("Passwords", back) { Text("One moment…") }
        LaunchedEffect(Unit) {
            module.vault.used()
            val news = module.autofill.sync(if (id == null) WHEN_UNLOCKED else WHEN_OPEN)
            // It can have been changed on the other device after it was offered, so it is looked up again.
            val found = module.autofill.matches(target.asker, WHEN_OPEN)
            val login = (if (id == null) found.singleOrNull() else found.firstOrNull { it.id == id })?.versions?.singleOrNull()?.login
            val values = login?.let(target::valuesOf).orEmpty()
            if (values.isEmpty()) choose = true
            else {
                if (!news) say("T could not look for changes on your other devices, so this login can be old.")
                onFill(values)
            }
        }
    }

    @Composable
    private fun Save() {
        // Outside the gate: it was typed before the vault opened, and it would be a pity to lose a new password to a lock.
        // The same for the result: it only says that it is done.
        var saved by keptThroughLock("saved") { mutableStateOf(false) }
        LaunchedEffect(saved) {
            if (!saved) return@LaunchedEffect
            say("Saved in T")
            finish()
        }
        val typed = keptThroughLock("typed") { module.autofill.take(intent.getStringExtra("typed")) }
        module.Gate(back) {
            if (typed == null) Page("Save a login", back) { Text("T was closed before it could save this. Please add the login by hand.") }
            else SaveScreen(module.vault, module.autofill, typed, onSaved = { saved = true }, back)
        }
    }

    private fun fillIn(values: List<Pair<AutofillId, String>>) {
        filledIn(values)?.let { setResult(RESULT_OK, it) }
        finish()
    }

    private fun say(text: String) = Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show()
}
