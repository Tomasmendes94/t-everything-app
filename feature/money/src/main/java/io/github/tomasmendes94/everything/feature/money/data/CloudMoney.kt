package io.github.tomasmendes94.everything.feature.money.data

import android.content.Context
import android.net.Uri
import io.github.tomasmendes94.everything.core.data.Change
import io.github.tomasmendes94.everything.core.data.Days
import io.github.tomasmendes94.everything.core.data.Fields
import io.github.tomasmendes94.everything.core.data.ModuleStore
import io.github.tomasmendes94.everything.feature.money.domain.AccountData
import io.github.tomasmendes94.everything.feature.money.domain.Balance
import io.github.tomasmendes94.everything.feature.money.domain.Bill
import io.github.tomasmendes94.everything.feature.money.domain.Budget
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.Entry
import io.github.tomasmendes94.everything.feature.money.domain.KnownBalance
import io.github.tomasmendes94.everything.feature.money.domain.MATCH_DAYS
import io.github.tomasmendes94.everything.feature.money.domain.MONTH_AFTER
import io.github.tomasmendes94.everything.feature.money.domain.MONTH_BEFORE
import io.github.tomasmendes94.everything.feature.money.domain.MonthView
import io.github.tomasmendes94.everything.feature.money.domain.Movement
import io.github.tomasmendes94.everything.feature.money.domain.Portfolio
import io.github.tomasmendes94.everything.feature.money.domain.Price
import io.github.tomasmendes94.everything.feature.money.domain.Statement
import io.github.tomasmendes94.everything.feature.money.domain.Stored
import io.github.tomasmendes94.everything.feature.money.domain.gapCents
import io.github.tomasmendes94.everything.feature.money.domain.isInvestment
import io.github.tomasmendes94.everything.feature.money.domain.knownBalance
import io.github.tomasmendes94.everything.feature.money.domain.merchantKey
import io.github.tomasmendes94.everything.feature.money.domain.merge
import io.github.tomasmendes94.everything.feature.money.domain.monthView
import io.github.tomasmendes94.everything.feature.money.domain.portfolio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth

/** Your money, the same on every device. See Synced.kt for what is where. */
class CloudMoney(private val context: Context, private val store: ModuleStore) : Money {
    private val prices = Prices(context)

    /** One at a time: each compares with what the one before it saved. */
    private val adding = Mutex()

    private val settings = store.settings.map { it?.let(MoneySettings::from) }.distinctUntilChanged()

    private val accounts: Flow<List<AccountData>?> = store.documents(BALANCES).map { documents ->
        documents?.mapNotNull { (id, fields) -> accountDataFrom(id, fields) }
    }.distinctUntilChanged()

    override val budget: Flow<Budget?> = settings.map { it?.budget }.distinctUntilChanged()

    override val bills: Flow<List<Bill>?> = store.documents(BILLS).map { documents ->
        documents?.mapNotNull { (id, fields) -> billFrom(id, fields) }?.sortedBy { it.name.lowercase() }
    }.distinctUntilChanged()

    /** What the balances of today need: everything since the last known ones. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val sinceBalances: Flow<List<Movement>?> = accounts.map { data -> data?.mapNotNull { it.balance?.balance?.date } }
        .distinctUntilChanged().flatMapLatest { dates ->
            if (dates.isNullOrEmpty()) flowOf(dates?.let { emptyList() }) else movements(Days(dates.min(), FAR))
        }

    override fun month(month: YearMonth, today: LocalDate): Flow<MonthView?> {
        val around = movements(Days(month.atDay(1).minusDays(MONTH_BEFORE), month.atEndOfMonth().plusDays(MONTH_AFTER)))
        val all = combine(around, sinceBalances) { some, others ->
            if (some == null || others == null) null else (some + others).distinctBy { it.id }
        }
        return combine(all, settings, bills, accounts) { movements, settings, bills, accounts ->
            if (movements == null || settings == null || bills == null || accounts == null) return@combine null
            monthView(month, today, movements, settings.budget, bills, { settings.rules[ruleId(it)] }, accounts)
        }.distinctUntilChanged().flowOn(Dispatchers.Default)
    }

    override fun portfolio(today: LocalDate): Flow<Portfolio?> = store.documents(INVESTMENTS).conflate().map { documents ->
        documents?.let { portfolio(it.stored().map(Stored::movement), today) }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    override suspend fun prices(isins: Set<String>): Map<String, Price> = prices.get(isins)

    override suspend fun import(file: Uri): Imported {
        val statement = withContext(Dispatchers.IO) {
            val bytes = try {
                context.contentResolver.openInputStream(file)?.use { it.readBytes() }
            } catch (e: IOException) {
                throw ImportException("T cannot open this file.", e)
            } catch (e: SecurityException) {
                throw ImportException("T may not open this file. Share it to T again.", e)
            }
            readExport(bytes ?: throw ImportException("T cannot open this file."))
        }
        return add(statement)
    }

    override suspend fun add(statement: Statement): Imported = withContext(Dispatchers.Default) {
        adding.withLock { compareAndSave(statement) }
    }

    private suspend fun compareAndSave(statement: Statement): Imported {
        if (accounts.first() == null) throw ImportException("Sign in to T first.")
        val days = Days(statement.from.minusDays(MATCH_DAYS), statement.to.plusDays(MATCH_DAYS))
        // The other device may have read the same. Without a connection, what this device knows has to do.
        withTimeoutOrNull(10_000) {
            store.sync(BALANCES)
            store.sync(MOVEMENTS, INVESTMENTS, days = days)
        }
        val old = accounts.first()?.firstOrNull { it.account == statement.account }
        val new = statement.knownBalance()
        val between = listOfNotNull(old?.balance, new).map { it.balance.date }.takeIf { it.size == 2 }.orEmpty()
        val stored = stored(Days((between + days.from).min(), (between + days.to).max())).first() ?: throw ImportException("Sign in to T first.")

        val merged = merge(statement, stored)
        val replaced = (merged.save.map { it.movement.id } + merged.delete.map { it.id }).toSet()
        val now = stored.map { it.movement }.filter { it.id !in replaced } + merged.save.map { it.movement }
        val gap = if (old?.balance != null && new != null) gapCents(old.balance, new, now) else null
        // An older file says nothing about the balance of now.
        val newest = new?.takeIf { old?.balance == null || it.balance.date >= old.balance.balance.date }
        val until = listOfNotNull(old?.until, minOf(statement.to, LocalDate.now())).max()
        store.change(
            merged.save.map { Change(it.movement.collection, it.movement.id, it.fields().paths()) } +
                merged.delete.map { Change(it.collection, it.id, null) } +
                Change(BALANCES, statement.account.name, (newest?.fields().orEmpty() + (UNTIL to until.toString())).paths()),
        )
        return Imported(statement.account, statement.from, statement.to, merged.added, merged.known, statement.notRead, statement.balance, gap)
    }

    override fun choose(entry: Entry, category: Category, always: Boolean) {
        val movement = entry.movement
        store.save(movement.collection, movement.id, mapOf(listOf(CHOSEN) to category.name))
        val merchant = merchantKey(movement.text)
        if (!always || movement.isInvestment || merchant.isEmpty()) return
        store.saveSettings(mapOf(listOf(RULES, ruleId(merchant)) to category.name))
    }

    override fun saveBudget(budget: Budget) = store.saveSettings(BUDGET to budget.fields())

    override fun saveBill(bill: Bill) = store.save(BILLS, bill.id, bill.fields().paths())

    override fun deleteBill(id: String) = store.delete(BILLS, id)

    override fun saveBalance(balance: Balance) =
        store.save(BALANCES, balance.account.name, KnownBalance(balance, dayCents = null).fields().paths())

    /** Sends and fetches recent changes. Suspends for as long as there is no connection. */
    suspend fun syncCloud(today: LocalDate = LocalDate.now()) {
        store.sync(BILLS, BALANCES)
        store.sync(MOVEMENTS, INVESTMENTS, days = Days(today.minusDays(MONTH_BEFORE), today))
    }

    private fun movements(days: Days): Flow<List<Movement>?> = stored(days).map { all -> all?.map { it.movement } }

    /** An import gives a new answer for every line it saves. Only the last one matters, and it must not get lost in a full queue. */
    private fun stored(days: Days): Flow<List<Stored>?> =
        combine(store.documents(MOVEMENTS, days).conflate(), store.documents(INVESTMENTS, days).conflate()) { movements, investments ->
            if (movements == null || investments == null) null else movements.stored() + investments.stored()
        }

    private fun Map<String, Fields>.stored() = mapNotNull { (id, fields) -> storedFrom(id, fields) }

    private fun Fields.paths() = mapKeys { listOf(it.key) }

    private companion object {
        const val BILLS = "bills"
        const val BALANCES = "balances"
        val FAR: LocalDate = LocalDate.of(2999, 12, 31)
    }
}
