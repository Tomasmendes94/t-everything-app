package io.github.tomasmendes94.everything.feature.money.bank

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.content.edit
import androidx.core.net.toUri
import io.github.tomasmendes94.everything.core.ai.Ai
import io.github.tomasmendes94.everything.core.ai.AiException
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.data.ModuleStore
import io.github.tomasmendes94.everything.feature.money.data.ImportException
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.Account
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import org.json.JSONObject
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * The bank connection through T's cloud function, which has the key. Fetching runs in [scope], so that it
 * goes on when you leave the screen, and one at a time.
 *
 * Trade Republic only gives a day and an amount for each movement, so of that one T takes the balance. The
 * movements come from its export.
 */
class EnableBankingLink(
    override val account: Account,
    context: Context,
    cloud: Cloud,
    private val store: ModuleStore,
    private val money: Money,
    private val scope: CoroutineScope,
) : BankLink {
    private val ai = Ai(cloud)
    private val app = context.packageName
    private val prefs = context.getSharedPreferences("money_bank", Context.MODE_PRIVATE)
    private val lock = Mutex()

    // Caixa was the only one at first, and its names stay.
    private val field = if (account == Account.CAIXA) "bank" else "bank${account.name}"
    private val stateKey = if (account == Account.CAIXA) "state" else "state${account.name}"

    override val state: Flow<BankState?> =
        store.settings.map { settings -> settings?.let { bankState(Saved.read(it[field]), today()) } }

    override suspend fun start(): Uri {
        // Comes back with the answer of the bank, so that no other link can connect T to an account.
        // It begins with the app's ID: the return page opens that app, which in a debug build ends in ".debug".
        val state = "$app~${UUID.randomUUID()}"
        prefs.edit { putString(stateKey, state) }
        return read { call("start", JSONObject().put("state", state).put("bank", account.name)).getString("url") }.toUri()
    }

    /** Whether [returned] answers what this bank was asked last. */
    fun asked(returned: Uri): Boolean = prefs.getString(stateKey, null).let { it != null && it == returned.getQueryParameter("state") }

    /** What the browser came back with: connects and fetches all the history. Returns the same as [sync]. */
    suspend fun finish(returned: Uri): Int? = alone {
        val expected = prefs.getString(stateKey, null)
        if (expected == null || returned.getQueryParameter("state") != expected) {
            throw BankException("This answer from the bank was used already, or is not for this device. Start again in T.")
        }
        prefs.edit { remove(stateKey) }
        val code = returned.getQueryParameter("code") ?: throw BankException(
            if (returned.getQueryParameter("error") == "access_denied") {
                "You did not give permission."
            } else {
                "The bank did not give permission. Start again."
            },
        )
        val saved = read { session(call("session", JSONObject().put("code", code))) }
        if (saved.accounts.isEmpty()) throw BankException("The bank gave T no current account in euros.")
        save(saved)
        try {
            // Banks give the whole history only just after you gave permission.
            fetch(saved, present = true)
        } catch (e: BankException) {
            throw BankException("Connected, but nothing was fetched yet. ${e.message}", e)
        }
    }

    override suspend fun sync(): Int? = alone {
        fetch(saved() ?: throw BankException("Connect the bank first."), present = true)
    }

    /** For the background. Never throws: a problem shows in [state]. */
    suspend fun syncIfDue() {
        try {
            alone {
                // Your other device may just have fetched.
                withTimeoutOrNull(5_000) { store.sync() }
                val saved = saved()
                if (saved != null && saved.due(Instant.now(), today())) fetch(saved, present = false)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.i(TAG, "The bank was not fetched", e)
        }
    }

    override suspend fun disconnect() = alone {
        val saved = saved() ?: return@alone
        try {
            call("disconnect", JSONObject().put("session", saved.session))
            store.saveSettings(field to null)
        } catch (e: BankException) {
            // Forgetting it here would leave the permission at the bank with no way to take it back.
            save(saved.copy(problem = "Could not take back the permission. ${e.message}"))
        }
    }

    /** [present]: you are using T now, so the bank's limit on fetches does not count. */
    private suspend fun fetch(saved: Saved, present: Boolean): Int? {
        try {
            if (saved.expired(today())) throw BankException(PERMISSION_AGAIN)
            val added = if (account == Account.CAIXA) movements(saved, present) else balance(saved, present)
            record(saved) { it.copy(lastSync = Instant.now(), lastTry = Instant.now(), problem = null) }
            return added
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val shown = when (e) {
                is BankException -> e
                is ImportException -> BankException(e.message.orEmpty(), e)
                else -> BankException("T could not save what the bank sent. Try again.", e)
            }
            // Taken back at the bank, long before its end: then only connecting again helps.
            val gone = shown.message == PERMISSION_AGAIN
            record(saved) {
                it.copy(until = if (gone) minOf(it.until, today().minusDays(1)) else it.until, lastTry = Instant.now(), problem = shown.message)
            }
            throw shown
        }
    }

    private suspend fun movements(saved: Saved, present: Boolean): Int {
        val from = saved.from()
        val accounts = saved.accounts.map { account ->
            val input = JSONObject().put("account", account.uid).put("from", (from ?: today()).toString())
                .put("all", from == null).put("present", present)
            read { fetched(call("movements", input)) }
        }
        return money.add(statement(accounts, from)).added
    }

    /** Leaves alone until when T has movements: a balance does not say what you spent. */
    private suspend fun balance(saved: Saved, present: Boolean): Int? {
        val balances = saved.accounts.map { one ->
            val input = JSONObject().put("account", one.uid).put("bank", account.name).put("present", present)
            read { balance(account, call("balance", input)) } ?: throw BankException("${account.title} gave no balance. Try again later.")
        }
        money.saveBalance(total(balances))
        return null
    }

    private suspend fun call(step: String, input: JSONObject): JSONObject = try {
        ai.bank(step, input)
    } catch (e: AiException) {
        throw BankException(e.message.orEmpty(), e)
    }

    /** For an answer that is not as it should be. */
    private inline fun <T> read(answer: () -> T): T = try {
        answer()
    } catch (e: JSONException) {
        throw BankException(UNUSABLE, e)
    } catch (e: DateTimeException) {
        throw BankException(UNUSABLE, e)
    }

    private suspend fun saved(): Saved? = store.settings.first()?.let { Saved.read(it[field]) }

    private fun save(saved: Saved) = store.saveSettings(field to saved.fields())

    /** Not when the other device connected again or disconnected in the meantime. */
    private suspend fun record(used: Saved, change: (Saved) -> Saved) {
        val now = saved()
        if (now?.session == used.session) save(change(now))
    }

    private suspend fun <T> alone(block: suspend () -> T): T =
        // The failure is carried out as a value: thrown inside [scope] it could cancel the app's other work.
        scope.async { runCatching { lock.withLock { block() } } }.await().getOrThrow()

    private fun today() = LocalDate.now(BANK_ZONE)

    private companion object {
        const val TAG = "Bank"
        const val UNUSABLE = "The bank connection gave no usable answer. Try again."
    }
}
