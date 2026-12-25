package io.github.tomasmendes94.everything.feature.money

/** The Application class. Activities that Android starts by itself reach the module through it. */
interface MoneyHost {
    val money: MoneyModule
}
