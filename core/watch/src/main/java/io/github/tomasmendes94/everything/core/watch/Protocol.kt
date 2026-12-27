package io.github.tomasmendes94.everything.core.watch

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime

// What the phone and the watch tell each other. Both apps have this module, but they are not updated at the same moment:
// what is added later has to be optional.
//
// All but the last are data items, which Google Play services keeps and delivers once the other device is in reach.

/** Phone to watch: a [WatchDay]. */
const val DAY_PATH = "/day"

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
    /** When the phone sent it, in milliseconds. */
    val sent: Long = 0,
) {
    fun toBytes(): ByteArray = JSONObject()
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
                handled.keys().asSequence().associateWith(handled::getInt), getLong("sent"),
            )
        }
    }
}

/** Calories you added with one tap on the watch. */
data class QuickAdd(
    val id: String,
    /** When you tapped, which can be long before the phone hears of it. */
    val at: LocalDateTime,
    val kcal: Int,
    val undone: Boolean = false,
) {
    /** Goes up with every change, so that both sides know which one the other has seen. */
    val stage: Int get() = if (undone) UNDONE else ADDED

    fun toJson(): JSONObject = JSONObject().put("id", id).put("at", at.toString()).put("kcal", kcal).put("undone", undone)

    fun toBytes(): ByteArray = toJson().toString().toByteArray()

    companion object {
        const val ADDED = 1
        const val UNDONE = 2

        fun from(json: JSONObject): QuickAdd =
            QuickAdd(json.getString("id"), LocalDateTime.parse(json.getString("at")), json.getInt("kcal"), json.getBoolean("undone"))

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
