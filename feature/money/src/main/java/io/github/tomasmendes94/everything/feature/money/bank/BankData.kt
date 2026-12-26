package io.github.tomasmendes94.everything.feature.money.bank

import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.Balance
import io.github.tomasmendes94.everything.feature.money.domain.Line
import io.github.tomasmendes94.everything.feature.money.domain.Source
import io.github.tomasmendes94.everything.feature.money.domain.Statement
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// What the bank connection keeps and reads, without Android, so that it can be tested.

internal const val PERMISSION_AGAIN = "Give permission again."

/** The bank is in Portugal: its days are the ones there. */
internal val BANK_ZONE: ZoneId = ZoneId.of("Europe/Lisbon")

/** Fetching from a bit before the last time catches what the bank booked late. */
private const val OVERLAP_DAYS = 10L

/** A bank allows 4 fetches a day when you are not there; this makes 3. */
private val PAUSE = Duration.ofHours(8)

internal data class BankAccount(val uid: String, val name: String)

/** The field `bank` of the module's settings, so that your other device is connected too. */
internal data class Saved(
    val session: String,
    val until: LocalDate,
    val accounts: List<BankAccount>,
    val lastSync: Instant? = null,
    /** The last attempt, also one that failed. */
    val lastTry: Instant? = null,
    val problem: String? = null,
) {
    fun fields(): Map<String, Any> = listOfNotNull(
        "session" to session,
        "until" to until.toString(),
        "accounts" to accounts.map { mapOf("uid" to it.uid, "name" to it.name) },
        lastSync?.let { "lastSync" to it.toEpochMilli() },
        lastTry?.let { "lastTry" to it.toEpochMilli() },
        problem?.let { "problem" to it },
    ).toMap()

    /** Null to fetch all there is: nothing ever arrived. */
    fun from(): LocalDate? = lastSync?.atZone(BANK_ZONE)?.toLocalDate()?.minusDays(OVERLAP_DAYS)

    fun expired(today: LocalDate) = today > until

    /** Whether to fetch by itself. */
    fun due(now: Instant, today: LocalDate) = !expired(today) && (lastTry == null || Duration.between(lastTry, now) >= PAUSE)

    companion object {
        /** Null when not connected. */
        fun read(field: Any?): Saved? {
            val map = field as? Map<*, *> ?: return null
            return Saved(
                session = map["session"] as? String ?: return null,
                until = (map["until"] as? String)?.let(LocalDate::parse) ?: return null,
                accounts = (map["accounts"] as? List<*>).orEmpty().mapNotNull {
                    val account = it as? Map<*, *>
                    BankAccount(account?.get("uid") as? String ?: return@mapNotNull null, account["name"] as? String ?: "")
                },
                lastSync = (map["lastSync"] as? Number)?.let { Instant.ofEpochMilli(it.toLong()) },
                lastTry = (map["lastTry"] as? Number)?.let { Instant.ofEpochMilli(it.toLong()) },
                problem = map["problem"] as? String,
            )
        }
    }
}

internal fun bankState(saved: Saved?, today: LocalDate): BankState =
    if (saved == null) {
        BankState.NotConnected
    } else {
        BankState.Connected(saved.until, saved.lastSync, if (saved.expired(today)) PERMISSION_AGAIN else saved.problem)
    }

/** The answer to `/bank/session`. */
internal fun session(answer: JSONObject): Saved {
    val accounts = answer.getJSONArray("accounts")
    return Saved(
        session = answer.getString("session"),
        until = LocalDate.parse(answer.getString("until")),
        accounts = List(accounts.length()) { accounts.getJSONObject(it) }.map { BankAccount(it.getString("uid"), it.getString("name")) },
    )
}

/** What the bank has of one account. */
internal data class Fetched(val lines: List<Line>, val balance: Balance?, val to: LocalDate)

/** The balance in the answer to `/bank/balance` or `/bank/movements`. Null when the bank gave none. */
internal fun balance(account: Account, answer: JSONObject): Balance? =
    answer.optJSONObject("balance")?.let { Balance(account, LocalDate.parse(it.getString("date")), it.getLong("cents")) }

/** The balances of all the accounts at the bank, which are one account in T. */
internal fun total(balances: List<Balance>): Balance = Balance(balances.first().account, balances.maxOf { it.date }, balances.sumOf { it.cents })

/** The answer to `/bank/movements`. */
internal fun fetched(answer: JSONObject): Fetched {
    val movements = answer.getJSONArray("movements")
    return Fetched(
        lines = List(movements.length()) { movements.getJSONObject(it) }.map {
            Line(
                date = LocalDate.parse(it.getString("date")),
                cents = it.getLong("cents"),
                text = it.getString("text"),
                bankId = if (it.has("id")) it.getString("id") else null,
            )
        },
        balance = balance(Account.CAIXA, answer),
        to = LocalDate.parse(answer.getString("to")),
    )
}

/**
 * All the accounts at the bank are one account in T: one statement, with the balances added up.
 * [from] is what was asked for, null for all there was.
 */
internal fun statement(accounts: List<Fetched>, from: LocalDate?): Statement {
    val lines = accounts.flatMap { it.lines }
    // A reference that two accounts both use does not tell their lines apart.
    val ids = lines.groupingBy { it.bankId }.eachCount()
    val to = (accounts.map { it.to } + lines.map { it.date }).max()
    // Without every balance there is no total.
    val balances = accounts.mapNotNull { it.balance }.takeIf { it.size == accounts.size }
    return Statement(
        account = Account.CAIXA,
        source = Source.BANK,
        from = (lines.map { it.date } + listOfNotNull(from)).minOrNull() ?: to,
        to = to,
        lines = lines.map { if (it.bankId != null && ids.getValue(it.bankId) > 1) it.copy(bankId = null) else it },
        balance = balances?.maxOf { it.date }?.let { date -> Balance(Account.CAIXA, date, accounts.sumOf { it.balanceOn(date) }) },
    )
}

/** One account can have a balance of an earlier day than the other. */
private fun Fetched.balanceOn(date: LocalDate): Long =
    balance?.let { known -> known.cents + lines.filter { it.date > known.date && it.date <= date }.sumOf { it.cents } } ?: 0

/** [added] is null for a bank that only gives the balance. */
internal fun connected(added: Int?) = if (added == null) "Connected. T has the balance now." else "Connected. $added ${if (added == 1) "movement" else "movements"} added."
