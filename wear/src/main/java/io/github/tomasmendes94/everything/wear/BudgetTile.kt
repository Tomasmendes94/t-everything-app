package io.github.tomasmendes94.everything.wear

import android.content.ComponentName
import androidx.wear.protolayout.ActionBuilders.launchAction
import androidx.wear.protolayout.ColorBuilders
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.LayoutElementBuilders.Box
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.Row
import androidx.wear.protolayout.ModifiersBuilders.Background
import androidx.wear.protolayout.ModifiersBuilders.Corner
import androidx.wear.protolayout.ModifiersBuilders.Modifiers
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
class BudgetTile : Material3TileService(allowDynamicTheme = false, defaultColorScheme = TileColors) {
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
        val spent = money?.spentShare().takeIf { texts.amount != null }
        return primaryLayout(
            titleSlot = { text(texts.title.layoutString, color = small) },
            mainSlot = {
                Column.Builder().apply {
                    texts.amount?.let {
                        // With the cents, a large amount needs the smaller figures.
                        val size = if (it.length > 9) Typography.NUMERAL_SMALL else Typography.NUMERAL_MEDIUM
                        addContent(text(it.layoutString, typography = size, color = if (texts.warn) colorScheme.error else colorScheme.primary))
                    }
                    spent?.let { addContent(scale(it)) }
                    addContent(text(texts.note.layoutString, typography = Typography.BODY_MEDIUM, color = colorScheme.onSurface, maxLines = 2))
                    texts.asOf?.let { addContent(text(it.layoutString, typography = Typography.BODY_SMALL, color = if (money?.old == true) colorScheme.error else small)) }
                }.build()
            },
            bottomSlot = if (texts.amount == null || bills == 0) null else {
                { textEdgeButton(onClick = open, colors = filledTonalButtonColors(), labelContent = { text((if (bills == 1) "1 bill due" else "$bills bills due").layoutString) }) }
            },
            onClick = open,
        )
    }

    /** How much of the limit is spent: a line with the orange stop on it. */
    private fun scale(spent: Float): LayoutElement {
        val done = (SCALE - STOP_SIZE) * spent
        return Row.Builder()
            .addContent(bar(done, 6f, SEA))
            .addContent(bar(STOP_SIZE, STOP_SIZE, STOP))
            .addContent(bar(SCALE - STOP_SIZE - done, 6f, NAVY))
            .build()
    }

    private fun bar(width: Float, height: Float, color: Long) = Box.Builder().setWidth(dp(width)).setHeight(dp(height))
        .setModifiers(
            Modifiers.Builder().setBackground(
                Background.Builder().setColor(ColorBuilders.argb(color.toInt())).setCorner(Corner.Builder().setRadius(dp(if (width == height) height / 2 else 2f)).build()).build(),
            ).build(),
        ).build()

    private companion object {
        const val SCALE = 130f
        const val STOP_SIZE = 14f
    }
}
