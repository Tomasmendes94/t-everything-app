package io.github.tomasmendes94.everything.wear

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.content.edit
import androidx.wear.tiles.TileService
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import io.github.tomasmendes94.everything.core.watch.ENTRY_PATH
import io.github.tomasmendes94.everything.core.watch.QuickAdd
import io.github.tomasmendes94.everything.core.watch.REFRESH_PATH
import io.github.tomasmendes94.everything.core.watch.WATCH_PATH
import io.github.tomasmendes94.everything.core.watch.WatchApp
import io.github.tomasmendes94.everything.core.watch.WatchDay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.time.LocalDateTime
import java.util.UUID

/** Keeps the [Diary] on the watch and exchanges it with the phone. */
class Phone(private val context: Context, private val scope: CoroutineScope) {
    private val data = Wearable.getDataClient(context)
    private val prefs = context.getSharedPreferences("diary", Context.MODE_PRIVATE)
    private var asked = 0L

    private val _diary = MutableStateFlow(prefs.getString(DIARY, null)?.let(Diary::from) ?: Diary())
    val diary: StateFlow<Diary> = _diary.asStateFlow()

    fun add(kcal: Int) = change { it.add(QuickAdd(UUID.randomUUID().toString(), LocalDateTime.now(), kcal)) }

    fun undo(id: String) = change { it.undo(id) }

    /** New figures. The phone has handled the entries that are in them, so they need not wait for it any more. */
    suspend fun received(day: WatchDay) {
        change { it.received(day) }
        val stages = _diary.value.log.associate { it.entry.id to it.entry.stage }
        day.handled.filter { (id, stage) -> stage >= (stages[id] ?: 0) }.keys.forEach { id ->
            whenConnected { data.deleteDataItems(uri(ENTRY_PATH + id)).await() }
        }
    }

    /** Says which version this is, and offers again what the phone has not counted. Offering the same twice does nothing. */
    fun hello(problem: String? = null) {
        scope.launch {
            put(WATCH_PATH, WatchApp(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME, problem).toBytes())
            offer()
        }
    }

    /** Asks the phone for news if the figures are not from the last minutes. They come later, or not at all. */
    fun askForNews() {
        val now = System.currentTimeMillis()
        if (now - (_diary.value.day?.sent ?: 0) < FRESH_MILLIS || now - asked < ASK_AGAIN_MILLIS) return
        asked = now
        scope.launch {
            offer()
            whenConnected {
                Wearable.getNodeClient(context).connectedNodes.await().forEach {
                    Wearable.getMessageClient(context).sendMessage(it.id, REFRESH_PATH, null).await()
                }
            }
        }
    }

    @Synchronized
    private fun change(what: (Diary) -> Diary) {
        val new = what(_diary.value)
        if (new == _diary.value) return
        // Written at once: a tile's process can be gone a moment later.
        prefs.edit(commit = true) { putString(DIARY, new.toJson()) }
        _diary.value = new
        TileService.getUpdater(context).requestUpdate(CaloriesTile::class.java)
        if (new.waiting().isNotEmpty()) scope.launch { offer() }
    }

    private suspend fun offer() = _diary.value.waiting().forEach { put(ENTRY_PATH + it.id, it.toBytes()) }

    private suspend fun put(path: String, bytes: ByteArray) =
        whenConnected { data.putDataItem(PutDataRequest.create(path).setData(bytes).setUrgent()).await() }

    private suspend fun whenConnected(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: ApiException) {
            // Offered again when T opens, when you add something, or when a tile asks for news.
            Log.i("Phone", "Not sent: ${e.message}")
        }
    }

    private fun uri(path: String): Uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(path).build()

    private companion object {
        const val DIARY = "diary"
        const val FRESH_MILLIS = 10 * 60_000L
        const val ASK_AGAIN_MILLIS = 60_000L
    }
}
