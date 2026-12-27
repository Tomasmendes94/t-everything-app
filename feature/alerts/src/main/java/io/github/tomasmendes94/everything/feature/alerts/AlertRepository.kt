package io.github.tomasmendes94.everything.feature.alerts

import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.data.Days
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

/** The alerts of about the last month, the same on every device. */
class AlertRepository(private val cloud: Cloud, scope: CoroutineScope) {
    private val store = cloud.module("alerts")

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

    private companion object {
        const val ALERTS = "alerts"
        const val KEPT_DAYS = 30L
        const val LOAD_MILLIS = 3_000L
        val FAR: LocalDate = LocalDate.of(2999, 12, 31)
    }
}
