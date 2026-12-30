package io.github.tomasmendes94.everything.feature.money

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.module.CardOption
import io.github.tomasmendes94.everything.core.module.CardSettings
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.module.Place
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.module.Shortcut
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.watch.MoneyForWatch
import io.github.tomasmendes94.everything.core.watch.WatchMoney
import io.github.tomasmendes94.everything.feature.money.bank.EnableBankingLink
import io.github.tomasmendes94.everything.feature.money.data.CloudMoney
import io.github.tomasmendes94.everything.feature.money.data.Money
import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.forWatch
import io.github.tomasmendes94.everything.feature.money.ui.BillsScreen
import io.github.tomasmendes94.everything.feature.money.ui.MoneyScreen
import io.github.tomasmendes94.everything.feature.money.ui.MoneySettingsScreen
import io.github.tomasmendes94.everything.feature.money.ui.MoneyTab
import io.github.tomasmendes94.everything.feature.money.ui.ShopScreen
import io.github.tomasmendes94.everything.feature.money.ui.SortScreen
import io.github.tomasmendes94.everything.feature.money.ui.TodayMoney
import io.github.tomasmendes94.everything.feature.money.ui.TrendsScreen
import io.github.tomasmendes94.everything.feature.money.ui.moneyLine
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What you can still spend, where the money went, and what you own. */
class MoneyModule(context: Context, cloud: Cloud, private val scope: CoroutineScope) : FeatureModule, MoneyForWatch {
    override val id = "money"
    override val title = "Money"

    private val store = cloud.module(id)
    private val cloudMoney = CloudMoney(context.applicationContext, store, cloud.account.email)
    val money: Money = cloudMoney
    /** Caixa first. */
    val banks = Account.entries.map { EnableBankingLink(it, context.applicationContext, cloud, store, money, scope) }

    override val place = Place(TIcons.Wallet, Tone.Navy, "money/home")
    override val cardOptions = listOf(AMOUNTS, BAR, BILLS_SHOWN)

    override fun NavGraphBuilder.screens(nav: NavController) {
        composable(HOME) { entry ->
            MoneyScreen(
                money, banks.first(),
                startTab = MoneyTab.entries.firstOrNull { it.name == entry.arguments?.getString("tab") } ?: MoneyTab.MONTH,
                onOpenSettings = { nav.navigate(SETTINGS) },
                onTrends = { nav.navigate("money/trends?month=$it") },
                onSort = { nav.navigate(SORT) },
                onBills = { nav.navigate(BILLS) },
                onShop = { nav.navigate(shop(it)) },
                onBack = { nav.popBackStack() },
            )
        }
        composable(TRENDS) { entry ->
            TrendsScreen(
                money, start = entry.arguments?.getString("month")?.let(YearMonth::parse),
                onShop = { nav.navigate(shop(it)) }, onBack = { nav.popBackStack() },
            )
        }
        composable(SHOP) { entry -> ShopScreen(money, entry.arguments?.getString("key").orEmpty(), onBack = { nav.popBackStack() }) }
        composable(SORT) { SortScreen(money, onBack = { nav.popBackStack() }) }
        composable(BILLS) { BillsScreen(money, onBack = { nav.popBackStack() }) }
        composable(SETTINGS) { MoneySettingsScreen(money, banks, onBills = { nav.navigate(BILLS) }, onBack = { nav.popBackStack() }) }
    }

    @Composable
    override fun line(card: CardSettings) = moneyLine(money, card[AMOUNTS])

    @Composable
    override fun TodayCard(nav: NavController, card: CardSettings) = TodayMoney(money, card[AMOUNTS], card[BAR], card[BILLS_SHOWN], onOpen = { nav.navigate("money/home?tab=${it.name}") })

    override val shortcuts = listOf(Shortcut("open", "Money", R.drawable.shortcut_money, "money/home?tab=${MoneyTab.MONTH.name}"))

    override suspend fun reminders(from: LocalDate, to: LocalDate): List<Reminder> = emptyList()

    override suspend fun refresh() {
        // On its own: the bank can take longer than a refresh may last.
        banks.forEach { scope.launch { it.syncIfDue() } }
        cloudMoney.syncCloud()
    }

    override fun watchMoney(today: LocalDate): Flow<WatchMoney?> = money.month(YearMonth.from(today), today).map { it?.forWatch() }.distinctUntilChanged()

    private companion object {
        val AMOUNTS = CardOption.Switch("amounts", "Show amounts")
        val BAR = CardOption.Switch("bar", "Spending bar", default = false)
        val BILLS_SHOWN = CardOption.Choice("bills", "Bills coming up", listOf(0, 1, 3, 5), 1) { if (it == 0) "None" else "$it" }

        const val HOME = "money/home?tab={tab}"
        const val SETTINGS = "money/settings"
        const val TRENDS = "money/trends?month={month}"
        const val SHOP = "money/shop/{key}"
        const val SORT = "money/sort"
        const val BILLS = "money/bills"

        fun shop(merchantKey: String) = "money/shop/${Uri.encode(merchantKey)}"
    }
}
