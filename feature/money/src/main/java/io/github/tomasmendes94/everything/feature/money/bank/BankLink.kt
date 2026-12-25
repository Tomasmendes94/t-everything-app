package io.github.tomasmendes94.everything.feature.money.bank

import android.net.Uri
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** The connection with Caixa through Enable Banking, a licensed reader of bank accounts. T never sees your bank password. */
interface BankLink {
    /** Null while loading or signed out. */
    val state: Flow<BankState?>

    /** The page where you give permission. Open it in the browser; the bank then sends you back to T. [BankException] */
    suspend fun start(): Uri

    /** Fetches what is new and saves it. Returns how many movements were added. [BankException] */
    suspend fun sync(): Int

    /** Takes back the permission. What was fetched stays. */
    suspend fun disconnect()
}

sealed interface BankState {
    data object NotConnected : BankState

    data class Connected(
        /** You have to give permission again after this day. */
        val until: LocalDate,
        val lastSync: Instant?,
        /** Why the last attempt failed. Can be shown as it is. */
        val problem: String?,
    ) : BankState
}

/** [message] can be shown as it is. */
class BankException(message: String, cause: Throwable? = null) : Exception(message, cause)
