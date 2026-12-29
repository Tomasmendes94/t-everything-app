package io.github.tomasmendes94.everything.wear

import android.content.ComponentName
import androidx.wear.protolayout.ActionBuilders.launchAction
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.protolayout.material3.ButtonDefaults.filledTonalButtonColors
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textEdgeButton
import androidx.wear.protolayout.modifiers.clickable
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.Material3TileService
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import io.github.tomasmendes94.everything.core.watch.WatchMoney
import java.time.LocalDate

/** What is left to spend this month. A tap opens the bills. */
class BudgetTile : Material3TileService(allowDynamicTheme = false, defaultColorScheme = MoneyColors) {
    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile {
        val phone = watchT.phone
        phone.askForNews()
        return Tile.Builder()
            .setTileTimeline(Timeline.fromLayoutElement(layout(phone.money.value, LocalDate.now())))
            // The figures of a month that is over have to go.
            .setFreshnessIntervalMillis(FRESH_MILLIS)
            .build()
    }

    private fun MaterialScope.layout(money: WatchMoney?, today: LocalDate): LayoutElement {
        val texts = budgetText(money, today)
        val open = clickable(launchAction(ComponentName(this@BudgetTile, BillsActivity::class.java)))
        val bills = money?.bills.orEmpty().size
        val small = colorScheme.onSurfaceVariant
        return primaryLayout(
            titleSlot = { text(texts.title.layoutString) },
            mainSlot = {
                Column.Builder().apply {
                    texts.amount?.let {
                        addContent(text(it.layoutString, typography = Typography.NUMERAL_MEDIUM, color = if (texts.warn) colorScheme.error else colorScheme.primary))
                    }
                    addContent(text(texts.note.layoutString, typography = Typography.BODY_MEDIUM, color = small, maxLines = 2))
                    texts.asOf?.let { addContent(text(it.layoutString, typography = Typography.BODY_SMALL, color = if (money?.old == true) colorScheme.error else small)) }
                }.build()
            },
            bottomSlot = if (texts.amount == null || bills == 0) null else {
                { textEdgeButton(onClick = open, colors = filledTonalButtonColors(), labelContent = { text((if (bills == 1) "1 bill" else "$bills bills").layoutString) }) }
            },
            onClick = open,
        )
    }
}
