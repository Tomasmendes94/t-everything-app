package io.github.tomasmendes94.everything.watch

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.content.edit
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import io.github.tomasmendes94.everything.BuildConfig
import io.github.tomasmendes94.everything.core.watch.CaloriesForWatch
import io.github.tomasmendes94.everything.core.watch.DAY_PATH
import io.github.tomasmendes94.everything.core.watch.ENTRY_PATH
import io.github.tomasmendes94.everything.core.watch.MONEY_PATH
import io.github.tomasmendes94.everything.core.watch.MoneyForWatch
import io.github.tomasmendes94.everything.core.watch.QuickAdd
import io.github.tomasmendes94.everything.core.watch.UPDATE_PATH
import io.github.tomasmendes94.everything.core.watch.WATCH_PATH
import io.github.tomasmendes94.everything.core.watch.WatchApp
import io.github.tomasmendes94.everything.core.watch.WatchDay
import io.github.tomasmendes94.everything.core.watch.WatchMoney
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import java.time.LocalDate

/** The Application class. Android starts [WatchListener] by itself, and it reaches the link through this. */
interface WatchHost {
    val watchLink: WatchLink
}

/** Tells the watch the figures of today and what is left of the month, and saves what you add on it. Does nothing on a device without a watch. */
class WatchLink(
    private val context: Context,
    private val scope: CoroutineScope,
    private val calories: CaloriesForWatch,
    private val money: MoneyForWatch,
) {
    private val data = Wearable.getDataClient(context)
    private val busy = Mutex()

    /** ID of an entry -> "<stage>|<epoch day>". An entry can be offered again, and you may have deleted the meal by then. */
    private val handled = context.getSharedPreferences("watch_handled", Context.MODE_PRIVATE)

    private val _watch = MutableStateFlow<WatchApp?>(null)

    /** Null while no watch with T on it is known. */
    val watch: StateFlow<WatchApp?> = _watch.asStateFlow()

    private var following: Job? = null
    private var followed: LocalDate? = null
    private var lastSent: WatchDay? = null
    private var lastMoney: WatchMoney? = null

    fun start() {
        scope.launch { sync() }
    }

    /** The watch asks for news. */
    suspend fun refresh() {
        withTimeoutOrNull(REFRESH_MILLIS) {
            coroutineScope {
                launch { calories.refresh() }
                launch { money.refresh() }
            }
        }
        sync()
    }

    /** Saves what waits on the watch and sends it the figures. */
    suspend fun sync() = whenThereIsAWatch {
        busy.withLock {
            val items = items()
            val watch = items.firstOrNull { it.uri.path == WATCH_PATH }?.read(WatchApp::from) ?: return@withLock
            _watch.value = watch
            entries(items).forEach { entry ->
                if (entry.stage > stageOf(entry.id) && calories.quickAdd(entry)) {
                    handled.edit { putString(entry.id, "${entry.stage}|${LocalDate.now().toEpochDay()}") }
                }
            }
            forgetOld()
            send(items)
            withTimeoutOrNull(LOAD_MILLIS) { money.watchMoney(LocalDate.now()).filterNotNull().first() }?.let { send(it) }
            if (!BuildConfig.DEBUG) {
                if (watch.versionCode < BuildConfig.VERSION_CODE) {
                    WatchUpdateWorker.runOnce(context)
                } else if (items.any { it.uri.path == UPDATE_PATH }) {
                    data.deleteDataItems(uri(UPDATE_PATH)).await()
                }
            }
            follow()
        }
    }

    /** Sends every change of today and of the budget for as long as T runs. */
    private fun follow() {
        val today = LocalDate.now()
        if (followed == today && following?.isActive == true) return
        following?.cancel()
        followed = today
        following = scope.launch {
            launch {
                calories.watchDay(today).filterNotNull().conflate().collect {
                    whenThereIsAWatch { busy.withLock { send(items()) } }
                }
            }
            launch {
                money.watchMoney(today).filterNotNull().conflate().collect {
                    whenThereIsAWatch { busy.withLock { send(it) } }
                }
            }
        }
    }

    /**
     * Reads the day again instead of taking one from before the lock: the calories and the list of handled entries
     * have to belong together, or the watch counts an entry twice or not at all.
     */
    private suspend fun send(items: List<DataItem>) {
        val fresh = withTimeoutOrNull(LOAD_MILLIS) { calories.watchDay(LocalDate.now()).filterNotNull().first() } ?: return
        val day = fresh.copy(handled = entries(items).associate { it.id to stageOf(it.id) }.filterValues { it > 0 })
        val now = System.currentTimeMillis()
        lastSent?.let { if (day == it.copy(sent = 0) && now - it.sent < REPEAT_MILLIS) return }
        val sent = day.copy(sent = now)
        data.putDataItem(PutDataRequest.create(DAY_PATH).setData(sent.toBytes()).setUrgent()).await()
        lastSent = sent
    }

    private suspend fun send(money: WatchMoney) {
        val now = System.currentTimeMillis()
        lastMoney?.let { if (money == it.copy(sent = 0) && now - it.sent < REPEAT_MILLIS) return }
        val sent = money.copy(sent = now)
        data.putDataItem(PutDataRequest.create(MONEY_PATH).setData(sent.toBytes()).setUrgent()).await()
        lastMoney = sent
    }

    private suspend fun items(): List<DataItem> {
        val buffer = data.dataItems.await()
        return try {
            buffer.map { it.freeze() }
        } finally {
            buffer.release()
        }
    }

    private fun entries(items: List<DataItem>) =
        items.filter { it.uri.path.orEmpty().startsWith(ENTRY_PATH) }.mapNotNull { it.read(QuickAdd::from) }

    private fun stageOf(id: String): Int = handled.getString(id, null)?.substringBefore('|')?.toIntOrNull() ?: 0

    private fun forgetOld() {
        val limit = LocalDate.now().toEpochDay() - KEEP_DAYS
        val old = handled.all.filterValues { (it as? String)?.substringAfter('|')?.toLongOrNull()?.let { day -> day < limit } != false }.keys
        if (old.isNotEmpty()) handled.edit { old.forEach(::remove) }
    }

    /** Null for what another version of the watch app wrote in a way that this one does not know. */
    private fun <T> DataItem.read(from: (ByteArray) -> T): T? = try {
        this.data?.let(from)
    } catch (e: JSONException) {
        Log.w(TAG, "Not understood: $uri", e)
        null
    }

    private suspend fun whenThereIsAWatch(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: ApiException) {
            // This device cannot have a watch, such as a tablet, or Google Play services is busy. Tried again on the next sync.
            Log.i(TAG, "No connection to a watch: ${e.message}")
        }
    }

    internal companion object {
        const val TAG = "WatchLink"
        const val REFRESH_MILLIS = 12_000L
        const val LOAD_MILLIS = 5_000L

        /** The same figures again tell the watch that they are still right. */
        const val REPEAT_MILLIS = 5 * 60_000L

        /** Longer than a watch is likely to stay away from its phone. */
        const val KEEP_DAYS = 90L

        fun uri(path: String): Uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(path).build()
    }
}
