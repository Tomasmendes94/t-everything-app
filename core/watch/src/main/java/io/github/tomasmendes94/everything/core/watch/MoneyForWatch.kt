package io.github.tomasmendes94.everything.core.watch

import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** The module on the phone that has the budget. */
interface MoneyForWatch {
    /** Live. Null while loading or signed out. */
    fun watchMoney(today: LocalDate): Flow<WatchMoney?>

    /** Fetches what changed outside T. */
    suspend fun refresh()
}
