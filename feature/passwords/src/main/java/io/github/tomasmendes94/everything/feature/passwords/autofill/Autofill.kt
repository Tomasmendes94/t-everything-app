package io.github.tomasmendes94.everything.feature.passwords.autofill

import android.os.SystemClock
import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.core.vault.Saved
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.feature.passwords.domain.shown
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A login that was typed somewhere. */
internal class Typed(val asker: Asker, val username: String, val password: String) {
    override fun toString() = "Typed"

    private fun isSameUser(login: Login) = login.username.equals(username, ignoreCase = true)

    /** T has it already. */
    fun isIn(login: Login) = login.password == password && (username.isBlank() || isSameUser(login))

    /** The one of [logins] that this is most likely a new password for. The owner sees which one, and can choose another. */
    fun meant(logins: List<Login>): Login? = logins.firstOrNull { username.isNotBlank() && isSameUser(it) }
        // A password that T made before there was a username.
        ?: logins.firstOrNull { it.username.isBlank() && it.password == password }
        ?: logins.singleOrNull()?.takeIf { username.isBlank() }
}

/** A username that is there stays: with another one, it would be the login of another account. */
internal fun Login.changedTo(password: String, username: String) = copy(password = password, username = this.username.ifBlank { username.trim() })

/** What the service and the activity share. */
internal class Autofill(private val vault: Vault, private val scope: CoroutineScope) {
    private val vouchers = Vouchers(vault.state, scope)

    /** What you typed, until T's screen has it. Only in memory, and not in the intent, which Android keeps. */
    private val typed = ConcurrentHashMap<String, Typed>()

    @Volatile private var syncedAt = 0L

    /** False when what T has can be old. A second look within a few seconds of a good one is not worth the wait. */
    suspend fun sync(within: Duration): Boolean {
        if (syncedAt != 0L && SystemClock.elapsedRealtime() - syncedAt < FRESH) return true
        return vault.syncNow(within).also { if (it) syncedAt = SystemClock.elapsedRealtime() }
    }

    /** All that belong to [asker], in the order of their usernames, also with two versions. A site has [within] to say that an app is its own. */
    suspend fun matches(asker: Asker, within: Duration): List<Saved> {
        val all = vault.logins.value
        val good = all.filter { saved -> saved.versions.any { it.login?.let(asker::fit) == Fit.YES } }
        return good.ifEmpty {
            val vouched = if (asker is AppAsker) withTimeoutOrNull(within) { vouchers.vouched(asker, all.flatMap { saved -> saved.versions.mapNotNull { it.login } }) }.orEmpty() else emptySet()
            all.filter { saved -> saved.versions.any { it.login in vouched } }
        }.sortedBy { it.shown.username.lowercase() }
    }

    fun keep(new: Typed): String {
        val key = UUID.randomUUID().toString()
        typed[key] = new
        scope.launch {
            delay(1.minutes)
            typed -= key
        }
        return key
    }

    fun take(key: String?): Typed? = key?.let(typed::remove)

    private companion object {
        const val FRESH = 5_000
    }
}
