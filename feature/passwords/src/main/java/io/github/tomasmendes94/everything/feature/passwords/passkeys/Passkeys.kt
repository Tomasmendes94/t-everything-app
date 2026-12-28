package io.github.tomasmendes94.everything.feature.passwords.passkeys

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.RequiresApi
import androidx.credentials.provider.BeginGetCredentialRequest
import androidx.credentials.provider.BeginGetPublicKeyCredentialOption
import androidx.credentials.provider.CredentialEntry
import androidx.credentials.provider.PublicKeyCredentialEntry
import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.core.vault.Passkey
import io.github.tomasmendes94.everything.core.vault.Saved
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.core.vault.VaultResult
import io.github.tomasmendes94.everything.core.vault.VaultState
import io.github.tomasmendes94.everything.feature.passwords.autofill.Address
import io.github.tomasmendes94.everything.feature.passwords.autofill.fetchAssetLinks
import io.github.tomasmendes94.everything.feature.passwords.domain.name
import io.github.tomasmendes94.everything.feature.passwords.ui.Proof
import io.github.tomasmendes94.everything.feature.passwords.ui.prove
import java.security.GeneralSecurityException
import java.util.UUID
import kotlin.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A passkey in the vault. */
internal class Found(val login: Login, val passkey: Passkey) {
    val user get() = passkey.userName.ifBlank { passkey.userDisplayName }.ifBlank { login.username }.ifBlank { login.name }
}

/** Those of [rpId], by the name of the account. Also the ones that only one of the versions of a login has: which version is right is not asked here. */
internal fun List<Saved>.passkeysOf(rpId: String): List<Found> = flatMap { saved ->
    saved.versions.mapNotNull { it.login }.flatMap { login -> login.passkeys.filter { it.rpId == rpId }.map { Found(login, it) } }
}.distinctBy { it.passkey.credentialId }.sortedBy { it.user.lowercase() }

/** The logins that are for [rpId], or for a site in it: a passkey is good for all of them. Also those with two versions. */
internal fun List<Saved>.loginsOf(rpId: String): List<Saved> = filter { saved ->
    saved.versions.mapNotNull { it.login }.any { login ->
        login.sites.mapNotNull(Address::read).any { "www.${it.host}" == rpId || it.host == rpId || it.host.endsWith(".$rpId") }
    }
}

/** The one of [logins] that a passkey for [userName] belongs in, when there is no doubt. */
internal fun homeOf(logins: List<Saved>, userName: String): Saved? = logins
    .filter { saved -> userName.isNotBlank() && saved.versions.any { it.login?.username?.trim().equals(userName.trim(), ignoreCase = true) } }
    .singleOrNull()?.takeIf { it.versions.singleOrNull()?.login != null }

internal fun newLogin(rpId: String, passkey: Passkey) =
    Login(title = rpId, username = passkey.userName, sites = listOf(if (rpId == "localhost") "http://localhost" else "https://$rpId"), passkeys = listOf(passkey))

/** What came of an approval. */
internal sealed interface Signed {
    class Answer(val json: String) : Signed
    class No(val why: VaultResult) : Signed

    /** It is not in the vault any more. */
    data object Gone : Signed

    /** Its key is damaged. */
    data object Damaged : Signed
}

/** The owner proves who they are for each use, also while the vault is open. Then the passkey as it is now, and not as the screen had it. */
internal suspend fun Vault.signIn(proof: Proof, rpId: String, id: String, options: GetOptions, client: ClientData): Signed {
    val proven = prove(proof)
    if (proven != VaultResult.DONE) return Signed.No(proven)
    // Empty when the vault was locked again.
    val found = logins.value.passkeysOf(rpId).firstOrNull { it.passkey.credentialId == id && options.allows(it.passkey) }
        ?: return if (state.value is VaultState.Open) Signed.Gone else Signed.No(VaultResult.LOCKED)
    return withContext(Dispatchers.Default) {
        try {
            Signed.Answer(found.passkey.signIn(client))
        } catch (_: GeneralSecurityException) {
            Signed.Damaged
        } catch (_: IllegalArgumentException) {
            Signed.Damaged
        }
    }
}

/** What the service and the activity share. */
internal class Passkeys(private val scope: CoroutineScope, private val fetch: (host: String) -> String? = ::fetchAssetLinks) {
    /** Android gives T three seconds for a list, so a site that does not answer [within] that time was not reached. */
    suspend fun verdict(caller: Caller, rpId: String?, within: Duration): Verdict = caller.verdict(rpId) { host ->
        // In a scope of its own: the wait can end, but reading from the network cannot be stopped.
        val answer = scope.async(Dispatchers.IO) { fetch(host) }
        withTimeoutOrNull(within) { answer.await() }
    }
}

/** What a site or an app can be offered. */
internal class Offer(val entries: List<CredentialEntry>, /** Who asks may have passkeys of these, but T has none. */ val none: List<String>)

/** The sites that somebody asks for, with what T thinks of it. */
@RequiresApi(34)
internal suspend fun Context.verdicts(passkeys: Passkeys, request: BeginGetCredentialRequest, within: Duration): List<Pair<BeginGetPublicKeyCredentialOption, Verdict>> = coroutineScope {
    val caller = request.callingAppInfo?.let(::caller) ?: return@coroutineScope emptyList()
    // Side by side: Android does not wait longer for more of them.
    request.beginGetCredentialOptions.filterIsInstance<BeginGetPublicKeyCredentialOption>().take(MOST_OPTIONS).mapNotNull { option ->
        GetOptions.read(option.requestJson)?.let { async { option to passkeys.verdict(caller, it.rpId, within) } }
    }.awaitAll()
}

/** Only for an open vault. */
@RequiresApi(34)
internal fun Context.offer(vault: Vault, verdicts: List<Pair<BeginGetPublicKeyCredentialOption, Verdict>>): Offer {
    val good = verdicts.mapNotNull { (option, verdict) -> (verdict as? Verdict.Good)?.let { option to it.rpId } }
    val entries = good.map { (option, rpId) ->
        val options = GetOptions.read(option.requestJson)
        vault.logins.value.passkeysOf(rpId).filter { options?.allows(it.passkey) == true }.map { found ->
            PublicKeyCredentialEntry(
                this, found.user, passkeyErrand(PasskeyErrand.USE, found.passkey.credentialId), option,
                displayName = found.passkey.userDisplayName.ifBlank { found.login.name }.takeIf { it != found.user },
            )
        }
    }
    return Offer(entries.flatten(), good.map { it.second }.filterIndexed { i, _ -> entries[i].isEmpty() }.distinct())
}

internal enum class PasskeyErrand { CREATE, UNLOCK, USE }

/** Opens [PasskeyActivity]. Android puts the request in it, so it has to be mutable; it always goes to that activity. [id]: only a random number. */
@RequiresApi(34)
internal fun Context.passkeyErrand(errand: PasskeyErrand, id: String? = null): PendingIntent {
    val intent = Intent(this, PasskeyActivity::class.java).putExtra("errand", errand.name).putExtra("id", id)
        // Android takes two intents for the same one when they only differ in their extras.
        .setIdentifier(UUID.randomUUID().toString())
    return PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_MUTABLE)
}

private const val MOST_OPTIONS = 3
