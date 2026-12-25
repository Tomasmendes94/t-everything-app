package io.github.tomasmendes94.everything.feature.money.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.MonthView
import io.github.tomasmendes94.everything.feature.money.domain.shops
import io.github.tomasmendes94.everything.feature.money.domain.starts
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** The whole history, and what the screens about it need. [months] are oldest first. */
internal class Everything(val months: List<MonthView>) {
    /** Newest first. */
    val entries = months.asReversed().flatMap { it.entries }
    val shops = shops(entries)
    val starts = starts(entries.map { it.movement })
}

/** Null while loading or signed out. */
@Composable
internal fun everything(money: Money, today: LocalDate): Everything? {
    val all by remember(money, today) { money.history(today).map { it?.let(::Everything) }.flowOn(Dispatchers.Default) }.collectAsStateWithLifecycle(null)
    return all
}
