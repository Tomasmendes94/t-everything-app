package io.github.tomasmendes94.everything.feature.money

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.module.Shortcut
import io.github.tomasmendes94.everything.feature.money.bank.EnableBankingLink
import io.github.tomasmendes94.everything.feature.money.data.CloudMoney
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.ui.MoneyScreen
import io.github.tomasmendes94.everything.feature.money.ui.MoneySettingsScreen
import io.github.tomasmendes94.everything.feature.money.ui.MoneyTab
import io.github.tomasmendes94.everything.feature.money.ui.TodayMoney
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What you can still spend, where the money went, and what you own. */
class MoneyModule(context: Context, cloud: Cloud, private val scope: CoroutineScope) : FeatureModule {
    override val id = "money"
    override val title = "Money"

    private val store = cloud.module(id)
    private val cloudMoney = CloudMoney(context.applicationContext, store)
    val money: Money = cloudMoney
    val bank = EnableBankingLink(context.applicationContext, cloud, store, money, scope)

    override fun NavGraphBuilder.screens(nav: NavController) {
        composable(HOME) { entry ->
            MoneyScreen(
                money, bank,
                startTab = MoneyTab.entries.firstOrNull { it.name == entry.arguments?.getString("tab") } ?: MoneyTab.MONTH,
                onOpenSettings = { nav.navigate(SETTINGS) },
                onBack = { nav.popBackStack() },
            )
        }
        composable(SETTINGS) { MoneySettingsScreen(money, bank, onBack = { nav.popBackStack() }) }
    }

    @Composable
    override fun TodayCard(nav: NavController) = TodayMoney(money, onOpen = { nav.navigate("money/home?tab=${it.name}") })

    override val shortcuts = listOf(Shortcut("open", "Money", R.drawable.shortcut_money, "money/home?tab=${MoneyTab.MONTH.name}"))

    override suspend fun reminders(from: LocalDate, to: LocalDate): List<Reminder> = emptyList()

    override suspend fun refresh() {
        // On its own: the bank can take longer than a refresh may last.
        scope.launch { bank.syncIfDue() }
        cloudMoney.syncCloud()
    }

    private companion object {
        const val HOME = "money/home?tab={tab}"
        const val SETTINGS = "money/settings"
    }
}
