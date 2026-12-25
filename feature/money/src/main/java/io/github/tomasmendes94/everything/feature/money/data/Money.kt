package io.github.tomasmendes94.everything.feature.money.data

import android.net.Uri
import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.Balance
import io.github.tomasmendes94.everything.feature.money.domain.Bill
import io.github.tomasmendes94.everything.feature.money.domain.Budget
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.Entry
import io.github.tomasmendes94.everything.feature.money.domain.MonthView
import io.github.tomasmendes94.everything.feature.money.domain.Portfolio
import io.github.tomasmendes94.everything.feature.money.domain.Price
import io.github.tomasmendes94.everything.feature.money.domain.Statement
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.Flow

/** What the screens use. Flows give null while loading or signed out. Saving returns at once and works offline. */
interface Money {
    val budget: Flow<Budget?>
    val bills: Flow<List<Bill>?>

    /** The entries of [MonthView] are newest first. */
    fun month(month: YearMonth, today: LocalDate): Flow<MonthView?>

    /** Of everything that was ever read. */
    fun portfolio(today: LocalDate): Flow<Portfolio?>

    /** The last known price per ISIN. Shares without one are missing. Never throws. */
    suspend fun prices(isins: Set<String>): Map<String, Price>

    /** Reads an export of a bank. [ImportException] when it is not one, or T cannot read it; then nothing was saved. */
    suspend fun import(file: Uri): Imported

    /** Adds what is new in [statement]. The same line from a file and from the bank connection counts once. */
    suspend fun add(statement: Statement): Imported

    /** [always]: also for every other payment to the same merchant, earlier and later ones, that you gave no category yourself. */
    fun choose(entry: Entry, category: Category, always: Boolean)

    fun saveBudget(budget: Budget)
    fun saveBill(bill: Bill)
    fun deleteBill(id: String)
    fun saveBalance(balance: Balance)
}

data class Imported(
    val account: Account,
    val from: LocalDate,
    val to: LocalDate,
    val added: Int,
    /** Were already in T. */
    val known: Int,
    /** Lines that T did not understand, as they are in the file. They are not in the figures. */
    val notRead: List<String>,
    /** The balance in the file, if it has one. */
    val balance: Balance?,
    /** How much the movements in T differ from the balances the bank gave: something is missing or double. Null when they agree or cannot be compared. */
    val gapCents: Long?,
)

/** [message] can be shown as it is. */
class ImportException(message: String, cause: Throwable? = null) : Exception(message, cause)
