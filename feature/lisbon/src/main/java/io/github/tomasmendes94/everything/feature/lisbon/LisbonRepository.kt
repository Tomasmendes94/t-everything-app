package io.github.tomasmendes94.everything.feature.lisbon

import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.data.Days
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The tips that are not over, the same on every device. */
class LisbonRepository(cloud: Cloud, scope: CoroutineScope) {
    private val store = cloud.module("lisbon")

    /** The date of a tip is its last day. */
    private val days get() = Days(LocalDate.now(), FAR)

    /** Null while loading or signed out. */
    val tips: StateFlow<List<Tip>?> = store.documents(EVENTS, days).map { documents -> documents?.mapNotNull { (id, fields) -> Tip.from(id, fields) } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    val lastRun: StateFlow<LastRun?> = store.documents(JOBS).map { documents -> documents?.let { LastRun.from(it[EVENTS]) } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** The next run takes it into account. Null takes it back. */
    fun say(tip: Tip, opinion: Opinion?, reason: String? = null) = store.save(
        EVENTS, tip.id,
        mapOf(listOf("opinion") to opinion?.key, listOf("reason") to reason?.trim()?.ifEmpty { null }, listOf("opinionAt") to opinion?.let { System.currentTimeMillis() }),
    )

    suspend fun sync() {
        store.sync(EVENTS, days = days)
        store.sync(JOBS)
    }

    private companion object {
        const val EVENTS = "events"
        const val JOBS = "jobs"
        val FAR: LocalDate = LocalDate.of(2999, 12, 31)
    }
}
