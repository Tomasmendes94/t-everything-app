package io.github.tomasmendes94.everything.core.watch

import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** The module on the phone that has the calories. */
interface CaloriesForWatch {
    /** Live. Null while loading or signed out. */
    fun watchDay(today: LocalDate): Flow<WatchDay?>

    /** Saves [entry], or deletes it again when it was undone. Safe to repeat. False when it cannot be saved now. */
    suspend fun quickAdd(entry: QuickAdd): Boolean

    /** Fetches what changed outside T. */
    suspend fun refresh()
}
