package io.github.tomasmendes94.everything.feature.alerts

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.data.Days
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.util.UUID

/** The alerts of about the last month, the same on every device. */
class AlertRepository(context: Context, private val cloud: Cloud, scope: CoroutineScope) {
    private val store = cloud.module("alerts")
    private val prefs = context.getSharedPreferences("alerts", Context.MODE_PRIVATE)

    /** Only a name for this device in the list of devices. */
    private val device: String
        get() = prefs.getString(DEVICE, null) ?: UUID.randomUUID().toString().also { prefs.edit { putString(DEVICE, it) } }

    private val days get() = Days(LocalDate.now().minusDays(KEPT_DAYS), FAR)

    /** What was pushed to this device since T started. The database can take seconds to say so, such as after a sleep. */
    private val pushed = MutableStateFlow(emptyMap<String, Alert>())

    /** Newest first. Null while loading or signed out. */
    val alerts: StateFlow<List<Alert>?> = combine(store.documents(ALERTS, days), pushed) { documents, pushed ->
        documents?.mapNotNull { (id, fields) -> Alert.from(id, fields)?.let { id to it } }?.let { (pushed + it).values.sortedByDescending(Alert::sent) }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    /** For notifications: waits for the data, but not forever. What was pushed is there in any case, so that its notification stays. */
    suspend fun loaded(): Collection<Alert> = withTimeoutOrNull(LOAD_MILLIS) { alerts.filterNotNull().first() } ?: pushed.value.values

    /**
     * An alert that was pushed to this device. It has everything in it, so nothing has to be fetched.
     * Saving it here too makes it stay when T is closed. False when nobody is signed in: then it is not for this device.
     */
    fun received(alert: Alert): Boolean {
        if (cloud.account.email.value == null) return false
        pushed.update { it + (alert.id to alert) }
        store.save(ALERTS, alert.id, alert.fields().mapKeys { listOf(it.key) })
        return true
    }

    fun markSeen(alerts: List<Alert>) = alerts.filterNot { it.seen }.forEach { store.save(ALERTS, it.id, mapOf(listOf("seen") to true)) }

    suspend fun sync() = store.sync(ALERTS, days = days)

    /** Tells the server where to push alerts to, or not to push them to this device any more. */
    suspend fun register(wanted: Boolean) {
        if (cloud.account.email.value == null) return
        if (!wanted) return store.delete(DEVICES, device)
        val token = try {
            pushToken()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Without a connection or Google Play services. It is tried again about every hour.
            Log.i("Alerts", "No address for push messages", e)
            return
        }
        store.save(DEVICES, device, mapOf(listOf("token") to token, listOf("name") to Build.MODEL))
    }

    private companion object {
        const val ALERTS = "alerts"
        const val DEVICES = "devices"
        const val DEVICE = "device"
        const val KEPT_DAYS = 30L
        const val LOAD_MILLIS = 3_000L
        val FAR: LocalDate = LocalDate.of(2999, 12, 31)
    }
}
