package io.github.tomasmendes94.everything.feature.money.domain

import io.github.tomasmendes94.everything.core.watch.WatchBill
import io.github.tomasmendes94.everything.core.watch.WatchMoney

/** What the watch may show: no balance, and nothing about single payments. */
internal fun MonthView.forWatch() = WatchMoney(
    month = month,
    leftCents = leftCents,
    leftByCash = leftByCash,
    limitCents = limitCents,
    until = accounts.minOfOrNull { it.until },
    old = accounts.any { it.stale },
    bills = soon.map { WatchBill(it.bill.name, it.bill.cents, it.date, it.state == DueState.OVERDUE) },
)
