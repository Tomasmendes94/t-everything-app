package io.github.tomasmendes94.everything.feature.passwords.passkeys

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.annotation.RequiresApi
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.GetCredentialResponse
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.exceptions.domerrors.DataError
import androidx.credentials.exceptions.domerrors.InvalidStateError
import androidx.credentials.exceptions.domerrors.NotSupportedError
import androidx.credentials.exceptions.domerrors.SecurityError
import androidx.credentials.exceptions.publickeycredential.GetPublicKeyCredentialDomException
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.PendingIntentHandler
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.TTheme
import io.github.tomasmendes94.everything.core.ui.lightEdgeToEdge
import io.github.tomasmendes94.everything.feature.passwords.PasswordsModule
import io.github.tomasmendes94.everything.feature.passwords.autofill.WHEN_UNLOCKED
import io.github.tomasmendes94.everything.feature.passwords.ui.Detail
import io.github.tomasmendes94.everything.feature.passwords.ui.Page
import io.github.tomasmendes94.everything.feature.passwords.ui.Wide
import io.github.tomasmendes94.everything.feature.passwords.ui.kept
import io.github.tomasmendes94.everything.feature.passwords.ui.keptThroughLock
import io.github.tomasmendes94.everything.feature.passwords.ui.screenshotsAllowed
import kotlin.time.Duration.Companion.seconds

/**
 * On top of the browser or app that wants a passkey. Not exported: only the PendingIntents of [passkeyErrand] open it, and Android puts in who asks and
 * for what. Nothing of what T thought when it made the list is taken over: it is all looked at again here.
 */
@RequiresApi(34)
class PasskeyActivity : ComponentActivity() {
    private val module get() = PasswordsModule.current()

    override fun onCreate(savedInstanceState: Bundle?) {
        lightEdgeToEdge()
        super.onCreate(savedInstanceState)
        // VaultGate does this too, but only once it has drawn something.
        if (!screenshotsAllowed()) window.addFlags(FLAG_SECURE)
        window.setHideOverlayWindows(true)
        val errand = PasskeyErrand.valueOf(checkNotNull(intent.getStringExtra("errand")))
        setContent {
            TTheme {
                when (errand) {
                    PasskeyErrand.CREATE -> Create()
                    PasskeyErrand.USE -> Use()
                    PasskeyErrand.UNLOCK -> Unlocked()
                }
            }
        }
    }

    @Composable
    private fun Create() {
        val asked = PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent)
        val request = asked?.callingRequest as? CreatePublicKeyCredentialRequest
        val options = request?.let { CreateOptions.read(it.requestJson) }
        val refuse = { error: CreateCredentialException -> end { PendingIntentHandler.setCreateCredentialException(it, error) } }
        // Outside the gate: the passkey is in the vault by then, so the site has to hear of it, also when the vault has locked. It is no secret.
        var answer by keptThroughLock<MutableState<String?>>("answer") { mutableStateOf(null) }
        val made = answer
        LaunchedEffect(made) { if (made != null) end { PendingIntentHandler.setCreateCredentialResponse(it, CreatePublicKeyCredentialResponse(made)) } }
        when {
            made != null -> Page(CREATE_TITLE, {}) { Text("One moment…") }
            asked == null || options == null -> Now { refuse(refusal(DataError())) }
            !options.es256 -> Now { refuse(refusal(NotSupportedError())) }
            else -> Checked(CREATE_TITLE, caller(asked.callingAppInfo), options.rpId, onRefused = { refuse(refusal(SecurityError())) }, onCancel = { refuse(CreateCredentialCancellationException()) }) { good ->
                val back = { refuse(CreateCredentialCancellationException()) }
                BackHandler(onBack = back)
                module.Gate(back) {
                    CreateScreen(
                        module.vault, module.autofill, good, options, request.clientDataHash,
                        onMade = {
                            answer = it
                            // On its way already, but this also makes sure that it gets there.
                            module.syncSoon()
                        },
                        onExcluded = { refuse(refusal(InvalidStateError())) }, onFailed = { refuse(CreateCredentialUnknownException()) }, onCancel = back,
                    )
                }
            }
        }
    }

    @Composable
    private fun Use() {
        val asked = PendingIntentHandler.retrieveProviderGetCredentialRequest(intent)
        val option = asked?.credentialOptions?.firstNotNullOfOrNull { it as? GetPublicKeyCredentialOption }
        val options = option?.let { GetOptions.read(it.requestJson) }
        val id = intent.getStringExtra("id")
        val refuse = { error: GetCredentialException -> end { PendingIntentHandler.setGetCredentialException(it, error) } }
        val back = { refuse(GetCredentialCancellationException()) }
        if (asked == null || options == null || id == null) return Now { refuse(GetPublicKeyCredentialDomException(DataError())) }
        Checked(USE_TITLE, caller(asked.callingAppInfo), options.rpId, onRefused = { refuse(GetPublicKeyCredentialDomException(SecurityError())) }, back) { good ->
            BackHandler(onBack = back)
            module.Gate(back) {
                // Inside the gate: after a lock nobody finds it any more.
                var answer by kept<MutableState<String?>>("answer") { mutableStateOf(null) }
                LaunchedEffect(answer) { answer?.let { json -> end { PendingIntentHandler.setGetCredentialResponse(it, GetCredentialResponse(PublicKeyCredential(json))) } } }
                UseScreen(module.vault, good, options, id, option.clientDataHash, onSigned = { answer = it }, onFailed = { refuse(GetCredentialUnknownException()) }, back)
            }
        }
    }

    /** "Unlock T" in Android's list. The answer is a new list, so nothing is used here yet. */
    @Composable
    private fun Unlocked() {
        val request = PendingIntentHandler.retrieveBeginGetCredentialRequest(intent)
        // Back to the list as it was.
        val back: () -> Unit = { finish() }
        val list = { offer: Offer? -> end { PendingIntentHandler.setBeginGetCredentialResponse(it, BeginGetCredentialResponse(offer?.entries.orEmpty())) } }
        if (request == null) return Now(back)
        module.Gate(back) {
            var tries by kept("tries") { mutableIntStateOf(0) }
            var offer by kept<MutableState<Offer?>>("offer") { mutableStateOf(null) }
            var unknown by kept<MutableState<String?>>("unknown") { mutableStateOf(null) }
            var news by kept("news") { mutableStateOf(true) }
            LaunchedEffect(tries) {
                if (offer != null) return@LaunchedEffect
                module.vault.used()
                news = module.autofill.sync(WHEN_UNLOCKED)
                val verdicts = verdicts(module.passkeys, request, WITH_PATIENCE)
                unknown = verdicts.firstNotNullOfOrNull { (it.second as? Verdict.NoAnswer)?.rpId }
                val found = offer(module.vault, verdicts)
                if (found.entries.isNotEmpty() || unknown == null && found.none.isEmpty()) list(found) else offer = found
            }
            val now = offer
            val host = unknown
            Page(USE_TITLE, back) {
                when {
                    now == null -> Text("One moment…")
                    host != null -> NoAnswer(host, onAgain = {
                        offer = null
                        tries++
                    }, back)
                    else -> {
                        Text("T has no passkey for ${now.none.joinToString()} that fits here.")
                        if (!news) Detail("T could not look for changes on your other devices, so there can be one that it does not know yet.")
                        PrimaryButton(onClick = { list(null) }, Wide) { Text("Close") }
                    }
                }
            }
        }
    }

    /** Asks the site first whether the app is its own, if it is not a browser that asks. */
    @Composable
    private fun Checked(title: String, caller: Caller?, rpId: String?, onRefused: () -> Unit, onCancel: () -> Unit, content: @Composable (Verdict.Good) -> Unit) {
        var tries by keptThroughLock("tries to check") { mutableIntStateOf(0) }
        var verdict by keptThroughLock<MutableState<Verdict?>>("verdict") { mutableStateOf(null) }
        LaunchedEffect(tries) { if (verdict == null) verdict = if (caller == null) Verdict.Refused else module.passkeys.verdict(caller, rpId, WITH_PATIENCE) }
        BackHandler(onBack = onCancel)
        when (val now = verdict) {
            null -> Page(title, onCancel) { Text("One moment…") }
            Verdict.Refused -> Now(onRefused)
            is Verdict.NoAnswer -> Page(title, onCancel) {
                NoAnswer(now.rpId, onAgain = {
                    verdict = null
                    tries++
                }, onCancel)
            }
            is Verdict.Good -> content(now)
        }
    }

    @Composable
    private fun NoAnswer(rpId: String, onAgain: () -> Unit, onCancel: () -> Unit) {
        Text("T could not ask $rpId whether this app is its own, so it does not give it a passkey. Is there a connection?")
        PrimaryButton(onAgain, Wide) { Text("Try again") }
        QuietButton("Cancel", onCancel, Wide)
    }

    @Composable
    private fun Now(end: () -> Unit) = LaunchedEffect(Unit) { end() }

    private fun end(answer: (Intent) -> Unit) {
        if (isFinishing) return
        setResult(RESULT_OK, Intent().also(answer))
        finish()
    }

    private companion object {
        const val CREATE_TITLE = "New passkey"
        const val USE_TITLE = "Sign in with a passkey"
        val WITH_PATIENCE = 8.seconds
    }
}
