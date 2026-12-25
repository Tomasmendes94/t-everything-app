package io.github.tomasmendes94.everything.feature.money.data

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import io.github.tomasmendes94.everything.feature.money.domain.Price
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Prices in euro from LS Exchange, where Trade Republic trades. Its website has no official interface, so everything can
 * stop working: then the last known prices stay. They are only kept on this device.
 */
internal class Prices(context: Context) {
    private val saved = context.getSharedPreferences("money_prices", Context.MODE_PRIVATE)
    private val one = Mutex()

    suspend fun get(isins: Set<String>): Map<String, Price> = withContext(Dispatchers.IO) {
        one.withLock {
            val now = System.currentTimeMillis()
            // Crypto has no ISIN, and a search for "BTC" finds something else.
            val old = isins.filter { ISIN.matches(it) && now - saved.getLong(ASKED + it, 0) !in 0 until HOUR }
            try {
                old.forEach { isin ->
                    val price = fetch(isin)
                    saved.edit {
                        putLong(ASKED + isin, now)
                        if (price != null) putString(PRICE + isin, "${price.date} ${price.cents.toPlainString()}")
                    }
                }
            } catch (e: IOException) {
                Log.i(TAG, "No connection for prices", e) // the others would only wait too
            }
            isins.mapNotNull { isin -> saved.getString(PRICE + isin, null)?.let { priceFrom(isin, it) } }.associateBy { it.isin }
        }
    }

    private fun fetch(isin: String): Price? = try {
        val id = read("$SITE/.lstc/instrument/search/main?q=$isin")?.let { instrumentId(it, isin) }
        id?.let { read("$SITE/instrument/chart/dataForInstrument?instrumentId=$it&series=history") }?.let { lastPrice(it, isin) }
    } catch (e: JSONException) {
        Log.w(TAG, "The answer for a price changed", e)
        null
    }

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
        const val ASKED = "asked "
        const val PRICE = "price "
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

/** The last of the daily prices. On a trading day that is the price of a moment ago. */
internal fun lastPrice(answer: String, isin: String): Price? {
    val data = JSONObject(answer).getJSONObject("series").getJSONObject("history").getJSONArray("data")
    val last = data.optJSONArray(data.length() - 1) ?: return null
    val euro = last.get(1).toString().toBigDecimalOrNull()?.takeIf { it.signum() > 0 } ?: return null
    return Price(isin, euro.movePointRight(2), Instant.ofEpochMilli(last.getLong(0)).atZone(BERLIN).toLocalDate())
}

private val BERLIN = ZoneId.of("Europe/Berlin")
