package io.github.tomasmendes94.everything.feature.passwords.passkeys

import android.os.CancellationSignal
import android.os.OutcomeReceiver
import androidx.annotation.RequiresApi
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.domerrors.DomError
import androidx.credentials.exceptions.domerrors.NotSupportedError
import androidx.credentials.exceptions.domerrors.SecurityError
import androidx.credentials.exceptions.publickeycredential.CreatePublicKeyCredentialDomException
import androidx.credentials.provider.AuthenticationAction
import androidx.credentials.provider.BeginCreateCredentialRequest
import androidx.credentials.provider.BeginCreateCredentialResponse
import androidx.credentials.provider.BeginCreatePublicKeyCredentialRequest
import androidx.credentials.provider.BeginGetCredentialRequest
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.CreateEntry
import androidx.credentials.provider.CredentialProviderService
import androidx.credentials.provider.ProviderClearCredentialStateRequest
import io.github.tomasmendes94.everything.core.vault.VaultState
import io.github.tomasmendes94.everything.feature.passwords.PasswordsModule
import io.github.tomasmendes94.everything.feature.passwords.autofill.WHEN_OPEN
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Android asks here what T has for a site or an app that wants a passkey. Nothing about that goes into a log, also not when something fails. */
@RequiresApi(34)
class TCredentialService : CredentialProviderService() {
    private val module by lazy { PasswordsModule.current() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    override fun onBeginCreateCredentialRequest(
        request: BeginCreateCredentialRequest, cancellationSignal: CancellationSignal, callback: OutcomeReceiver<BeginCreateCredentialResponse, CreateCredentialException>,
    ) {
        val work = scope.launch {
            val problem = try {
                problemWith(request)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                CreateCredentialUnknownException()
            }
            if (problem != null) callback.onError(problem)
            else callback.onResult(BeginCreateCredentialResponse(listOf(CreateEntry("Your passwords in T", passkeyErrand(PasskeyErrand.CREATE)))))
        }
        cancellationSignal.setOnCancelListener { work.cancel() }
    }

    /** Null when T can offer to make it. A site that could not be asked is asked again after the tap, and there T can also say so. */
    private suspend fun problemWith(request: BeginCreateCredentialRequest): CreateCredentialException? = coroutineScope {
        val options = (request as? BeginCreatePublicKeyCredentialRequest)?.let { CreateOptions.read(it.requestJson) } ?: return@coroutineScope CreateCredentialUnknownException()
        if (!options.es256) return@coroutineScope refusal(NotSupportedError())
        val caller = request.callingAppInfo?.let(::caller) ?: return@coroutineScope refusal(SecurityError())
        val state = async { state() }
        if (module.passkeys.verdict(caller, options.rpId, FOR_A_LIST) == Verdict.Refused) refusal(SecurityError())
        else if (state.await() == null) CreateCredentialUnknownException()
        else null
    }

    override fun onBeginGetCredentialRequest(
        request: BeginGetCredentialRequest, cancellationSignal: CancellationSignal, callback: OutcomeReceiver<BeginGetCredentialResponse, GetCredentialException>,
    ) {
        val work = scope.launch {
            val answer = try {
                answer(request)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                BeginGetCredentialResponse()
            }
            callback.onResult(answer)
        }
        cancellationSignal.setOnCancelListener { work.cancel() }
    }

    private suspend fun answer(request: BeginGetCredentialRequest): BeginGetCredentialResponse = coroutineScope {
        val found = async { state().also { if (it is VaultState.Open) module.autofill.sync(WHEN_OPEN) } }
        val verdicts = verdicts(module.passkeys, request, FOR_A_LIST)
        // It can have locked in the meantime.
        val state = if (found.await() == null) null else module.vault.state.value
        fun ask(title: String) = BeginGetCredentialResponse(authenticationActions = listOf(AuthenticationAction(title, passkeyErrand(PasskeyErrand.UNLOCK))))
        when {
            state == null || verdicts.none { it.second != Verdict.Refused } -> BeginGetCredentialResponse()
            state is VaultState.Locked -> ask("Unlock T")
            // No passkeys, and no guess either: T's own screen says what is wrong, and asks the site again.
            verdicts.none { it.second is Verdict.Good } -> ask("T could not check this app")
            state !is VaultState.Open -> BeginGetCredentialResponse()
            else -> BeginGetCredentialResponse(offer(module.vault, verdicts).entries)
        }
    }

    /** Null when there is no vault. T may have been started for this. */
    private suspend fun state(): VaultState? =
        withTimeoutOrNull(FOR_A_LIST) { module.vault.state.first { it != VaultState.Looking } }?.takeIf { it is VaultState.Open || it is VaultState.Locked }

    /** T remembers nothing between two sign-ins. */
    override fun onClearCredentialStateRequest(request: ProviderClearCredentialStateRequest, cancellationSignal: CancellationSignal, callback: OutcomeReceiver<Void?, ClearCredentialException>) =
        callback.onResult(null)
}

internal fun refusal(error: DomError) = CreatePublicKeyCredentialDomException(error)

/** Android waits three seconds for a list. */
private val FOR_A_LIST = 2.seconds
