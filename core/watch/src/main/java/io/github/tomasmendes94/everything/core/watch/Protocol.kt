package io.github.tomasmendes94.everything.core.watch

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

// What the phone and the watch tell each other. Both apps have this module, but they are not updated at the same moment:
// what is added later has to be optional.
//
// All but the last are data items, which Google Play services keeps and delivers once the other device is in reach.

/** Phone to watch: a [WatchDay]. */
const val DAY_PATH = "/day"

/** Phone to watch: a [WatchMoney]. */
const val MONEY_PATH = "/money"

/** Watch to phone: a [QuickAdd] each, with its ID behind this. The watch deletes it when the phone has handled it. */
const val ENTRY_PATH = "/entry/"

/** Watch to phone: a [WatchApp]. */
const val WATCH_PATH = "/watch"

/** Phone to watch: a new version of the watch app, in the asset [APK_ASSET]. */
const val UPDATE_PATH = "/update"
const val APK_ASSET = "apk"
const val VERSION_CODE = "versionCode"

/** Watch to phone, a message: look for news now. Lost when the phone is out of reach. */
const val REFRESH_PATH = "/refresh"

/** The calories of one day. */
data class WatchDay(
    val date: LocalDate,
    val eaten: Int,
    /** Null when T cannot tell. */
    val burned: Int?,
    val burnedEstimated: Boolean,
    /** What the buttons add, in kcal. */
    val buttons: List<Int>,
    /** The [QuickAdd.stage] that [eaten] takes into account, by the ID of the entry. */
    val handled: Map<String, Int> = emptyMap(),
    /** The meals you saved to use again, the last used first. */
    val meals: List<WatchMeal> = emptyList(),
    /** When the phone sent it, in milliseconds. */
    val sent: Long = 0,
) {
    fun toBytes(): ByteArray = JSONObject()
        .put("meals", JSONArray(meals.map { it.toJson() }))
        .put("date", date.toString()).put("eaten", eaten).put("burned", burned).put("burnedEstimated", burnedEstimated)
        .put("buttons", JSONArray(buttons)).put("handled", JSONObject(handled)).put("sent", sent)
        .toString().toByteArray()

    companion object {
        fun from(bytes: ByteArray): WatchDay = JSONObject(bytes.decodeToString()).run {
            val buttons = getJSONArray("buttons")
            val handled = getJSONObject("handled")
            WatchDay(
                LocalDate.parse(getString("date")), getInt("eaten"), if (has("burned")) getInt("burned") else null,
                getBoolean("burnedEstimated"), List(buttons.length(), buttons::getInt),
                handled.keys().asSequence().associateWith(handled::getInt), optJSONArray("meals").objects(WatchMeal::from), getLong("sent"),
            )
        }
    }
}

/** A meal you saved on the phone. */
data class WatchMeal(val id: String, val name: String, val kcal: Int, /** When you usually eat it, a [mealTime]. */ val time: String) {
    internal fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("kcal", kcal).put("time", time)

    internal companion object {
        fun from(json: JSONObject) = WatchMeal(json.getString("id"), json.getString("name"), json.getInt("kcal"), json.getString("time"))
    }
}

/** The meal you most likely mean at this [hour]. The names are those of the slots of the Health module. */
fun mealTime(hour: Int): String = when (hour) {
    in 5..10 -> "BREAKFAST"
    in 12..14 -> "LUNCH"
    in 19..22 -> "DINNER"
    else -> "SNACK"
}

/** What is left of one month. Never what is in an account: a wrist is easy to read. */
data class WatchMoney(
    val month: YearMonth,
    /** Null when you have not set a limit. */
    val leftCents: Long?,
    /** The accounts, not the limit, decide [leftCents]. */
    val leftByCash: Boolean,
    val limitCents: Long?,
    /** The last day that all accounts have data for. Null without any. */
    val until: LocalDate?,
    /** [until] is so long ago that the figures are not to be trusted. */
    val old: Boolean,
    /** Not paid yet and due in the next two weeks. The overdue ones first. */
    val bills: List<WatchBill> = emptyList(),
    /** When the phone sent it, in milliseconds. */
    val sent: Long = 0,
) {
    fun toBytes(): ByteArray = JSONObject()
        .put("month", month.toString()).put("left", leftCents).put("byCash", leftByCash).put("limit", limitCents).put("until", until?.toString())
        .put("old", old).put("bills", JSONArray(bills.map { it.toJson() })).put("sent", sent)
        .toString().toByteArray()

    companion object {
        fun from(bytes: ByteArray): WatchMoney = JSONObject(bytes.decodeToString()).run {
            WatchMoney(
                YearMonth.parse(getString("month")), if (has("left")) getLong("left") else null, getBoolean("byCash"),
                if (has("limit")) getLong("limit") else null, optString("until").ifEmpty { null }?.let(LocalDate::parse), getBoolean("old"),
                optJSONArray("bills").objects(WatchBill::from), getLong("sent"),
            )
        }
    }
}

data class WatchBill(val name: String, val cents: Long, val date: LocalDate, val overdue: Boolean) {
    internal fun toJson(): JSONObject = JSONObject().put("name", name).put("cents", cents).put("date", date.toString()).put("overdue", overdue)

    internal companion object {
        fun from(json: JSONObject) =
            WatchBill(json.getString("name"), json.getLong("cents"), LocalDate.parse(json.getString("date")), json.getBoolean("overdue"))
    }
}

private fun <T> JSONArray?.objects(from: (JSONObject) -> T): List<T> = if (this == null) emptyList() else List(length()) { from(getJSONObject(it)) }

/** Calories or a saved meal that you added with one tap on the watch. */
data class QuickAdd(
    val id: String,
    /** When you tapped, which can be long before the phone hears of it. */
    val at: LocalDateTime,
    val kcal: Int,
    val undone: Boolean = false,
    /** The [WatchMeal] it is, or null for just calories. */
    val mealId: String? = null,
    val name: String? = null,
) {
    /** Goes up with every change, so that both sides know which one the other has seen. */
    val stage: Int get() = if (undone) UNDONE else ADDED

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("at", at.toString()).put("kcal", kcal).put("undone", undone).put("meal", mealId).put("name", name)

    fun toBytes(): ByteArray = toJson().toString().toByteArray()

    companion object {
        const val ADDED = 1
        const val UNDONE = 2

        fun from(json: JSONObject): QuickAdd =
            QuickAdd(
                json.getString("id"), LocalDateTime.parse(json.getString("at")), json.getInt("kcal"), json.getBoolean("undone"),
                json.optString("meal").ifEmpty { null }, json.optString("name").ifEmpty { null },
            )

        fun from(bytes: ByteArray): QuickAdd = from(JSONObject(bytes.decodeToString()))
    }
}

/** The watch app itself. */
data class WatchApp(val versionCode: Int, val versionName: String, /** Why the last update did not go in. */ val problem: String? = null) {
    fun toBytes(): ByteArray =
        JSONObject().put(VERSION_CODE, versionCode).put("versionName", versionName).put("problem", problem).toString().toByteArray()

    companion object {
        fun from(bytes: ByteArray): WatchApp = JSONObject(bytes.decodeToString()).run {
            WatchApp(getInt(VERSION_CODE), getString("versionName"), optString("problem").ifEmpty { null })
        }
    }
}
