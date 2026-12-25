package io.github.tomasmendes94.everything.feature.money.data

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import io.github.tomasmendes94.everything.feature.money.domain.MonthPrices
import io.github.tomasmendes94.everything.feature.money.domain.Price
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.math.RoundingMode
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Prices in euro from LS Exchange, where Trade Republic trades. Its website has no official interface, so everything can
 * stop working: then the last known prices stay. They are only kept on this device. It sees what is asked, never how much you have.
 */
internal class Prices(context: Context) {
    private val saved = context.getSharedPreferences("money_prices", Context.MODE_PRIVATE)
    private val one = Mutex()

    suspend fun get(isins: Set<String>): Map<String, Price> = withContext(Dispatchers.IO) {
        one.withLock { ask(isins) }
        isins.mapNotNull { isin -> saved.getString(PRICE + isin, null)?.let { priceFrom(isin, it) } }.associateBy { it.isin }
    }

    /**
     * What this device has, and after that also what was missing. [after] has the last day per ISIN that is needed. For an
     * ISIN that is asked again everything is replaced: a split changes the older prices too.
     */
    fun monthEnds(after: Map<String, LocalDate>): Flow<Map<String, MonthPrices>> = flow {
        emit(savedMonths(after.keys))
        one.withLock { ask(after.filter { (isin, day) -> saved.getString(MONTHS + isin, null).let { it == null || askedOn(it) <= day } }.keys) }
        emit(savedMonths(after.keys))
    }.flowOn(Dispatchers.IO)

    private fun savedMonths(isins: Set<String>): Map<String, MonthPrices> = isins.mapNotNull { isin ->
        val months = if (ISIN.matches(isin)) saved.getString(MONTHS + isin, null)?.let(::monthsFrom) else emptyMap()
        months?.let { isin to it }
    }.toMap()

    /** At most once an hour for each, but again on a new day: it can be the first of a month. The one answer has the price of now and all the old ones. */
    private suspend fun ask(isins: Set<String>) {
        val now = System.currentTimeMillis()
        // Crypto has no ISIN, and a search for "BTC" finds something else.
        val old = isins.filter { ISIN.matches(it) && saved.getLong(ASKED + it, 0).let { asked -> now - asked !in 0 until HOUR || dayOf(asked) != dayOf(now) } }
        try {
            old.forEach { isin ->
                currentCoroutineContext().ensureActive()
                val days = fetch(isin)
                saved.edit {
                    putLong(ASKED + isin, now)
                    days?.lastOrNull()?.let { putString(PRICE + isin, "${it.date} ${it.cents.toPlainString()}") }
                    // A site that suddenly does not know it is no reason to forget what it said before.
                    if (days != null && (days.isNotEmpty() || !saved.contains(MONTHS + isin))) putString(MONTHS + isin, monthsText(LocalDate.now(), lastOfMonths(days, LocalDate.now())))
                }
            }
        } catch (e: IOException) {
            Log.i(TAG, "No connection for prices", e) // the others would only wait too
        }
    }

    /** Every daily price, oldest first. None when the site does not know [isin], null when it gave no answer that T can read. */
    private fun fetch(isin: String): List<Price>? = try {
        read("$SITE/.lstc/instrument/search/main?q=$isin")?.let { found ->
            val id = instrumentId(found, isin) ?: return emptyList()
            read("$SITE/instrument/chart/dataForInstrument?instrumentId=$id&series=history")?.let { dailyPrices(it, isin) }
        }
    } catch (e: JSONException) {
        Log.w(TAG, "The answer for a price changed", e)
        null
    }

    private fun dayOf(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()

    private fun read(url: String): String? {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 8_000
            // Android would send the model of the phone.
            connection.setRequestProperty("User-Agent", "Mozilla/5.0")
            return if (connection.responseCode == 200) connection.inputStream.use { it.readBytes() }.decodeToString() else null
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val TAG = "Prices"
        const val SITE = "https://www.ls-tc.de/_rpc/json"
        const val ASKED = "history asked "
        const val PRICE = "price "
        const val MONTHS = "months "
        const val HOUR = 3_600_000L
        val ISIN = Regex("[A-Z]{2}[A-Z0-9]{9}[0-9]")
    }
}

private fun priceFrom(isin: String, saved: String): Price? {
    val (date, cents) = saved.split(' ').takeIf { it.size == 2 } ?: return null
    return Price(isin, cents.toBigDecimalOrNull() ?: return null, LocalDate.parse(date))
}

/** The site's own number for [isin], from its answer to a search. */
internal fun instrumentId(answer: String, isin: String): Long? {
    val found = JSONArray(answer)
    return (0 until found.length()).mapNotNull(found::optJSONObject).firstOrNull { it.optString("isin") == isin }?.getLong("instrumentId")
}

/** The daily prices, oldest first. On a trading day the last one is the price of a moment ago. */
internal fun dailyPrices(answer: String, isin: String): List<Price> {
    val data = JSONObject(answer).getJSONObject("series").getJSONObject("history").getJSONArray("data")
    return (0 until data.length()).mapNotNull(data::optJSONArray).mapNotNull { day ->
        val euro = day.get(1).toString().toBigDecimalOrNull()?.takeIf { it.signum() > 0 } ?: return@mapNotNull null
        Price(isin, euro.movePointRight(2), Instant.ofEpochMilli(day.getLong(0)).atZone(BERLIN).toLocalDate())
    }
}

/** For each month before the one of [today]: the price of its last trading day, unless the trading had stopped by then. */
internal fun lastOfMonths(days: List<Price>, today: LocalDate): MonthPrices =
    days.associateBy { YearMonth.from(it.date) } // the last one of a month stays
        .filter { (month, price) -> month < YearMonth.from(today) && price.date >= month.atEndOfMonth().minusDays(7) }
        .mapValues { it.value.cents }

/** The day that they were asked, and then month and price. */
internal fun monthsText(asked: LocalDate, months: MonthPrices) =
    (listOf(asked.toString()) + months.map { (month, cents) -> "$month=${cents.setScale(4, RoundingMode.HALF_UP).toPlainString()}" }).joinToString(" ")

internal fun askedOn(text: String): LocalDate = LocalDate.parse(text.substringBefore(' '))

internal fun monthsFrom(text: String): MonthPrices =
    text.split(' ').drop(1).associate { YearMonth.parse(it.substringBefore('=')) to it.substringAfter('=').toBigDecimal() }

private val BERLIN = ZoneId.of("Europe/Berlin")
