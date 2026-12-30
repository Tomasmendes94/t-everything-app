package io.github.tomasmendes94.everything.wear

import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.Spacer
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.protolayout.material3.ButtonColors
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.buttonGroup
import androidx.wear.protolayout.material3.ButtonDefaults.filledTonalButtonColors
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textButton
import androidx.wear.protolayout.material3.textEdgeButton
import androidx.wear.protolayout.modifiers.LayoutModifier
import androidx.wear.protolayout.modifiers.clickable
import androidx.wear.protolayout.modifiers.contentDescription
import androidx.wear.protolayout.types.argb
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.Material3TileService
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import io.github.tomasmendes94.everything.core.watch.QuickAdd
import java.time.LocalDateTime

/** What you ate today, and a button for each of the usual amounts. A tap adds it without opening anything. */
class CaloriesTile : Material3TileService(allowDynamicTheme = false, defaultColorScheme = TileColors) {
    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile {
        val phone = watchT.phone
        // Set only in the request that the tap itself causes.
        val tapped = requestParams.currentState.lastClickableId
        when {
            tapped.startsWith(ADD) -> tapped.removePrefix(ADD).toIntOrNull()?.let(phone::add)
            tapped.startsWith(UNDO) -> phone.undo(tapped.removePrefix(UNDO))
        }
        phone.askForNews()
        return Tile.Builder()
            .setTileTimeline(Timeline.fromLayoutElement(layout(phone.diary.value, LocalDateTime.now())))
            // Undo goes away by itself, and a new day starts at zero.
            .setFreshnessIntervalMillis(FRESH_MILLIS)
            .build()
    }

    private fun MaterialScope.layout(diary: Diary, now: LocalDateTime): LayoutElement {
        val undoable = diary.undoable(now)
        return primaryLayout(
            titleSlot = { text("Eaten today".layoutString, color = colorScheme.onSurfaceVariant) },
            mainSlot = {
                Column.Builder().setWidth(expand()).setHeight(expand())
                    .addContent(text(kcal(diary.eaten(now.toLocalDate())).layoutString, typography = Typography.NUMERAL_MEDIUM, color = colorScheme.primary))
                    .addContent(text(diary.note(now.toLocalDate()).layoutString, typography = Typography.BODY_SMALL, color = colorScheme.onSurface))
                    .addContent(Spacer.Builder().setHeight(dp(6f)).build())
                    .addContent(
                        buttonGroup {
                            diary.buttons.forEach { amount ->
                                buttonGroupItem {
                                    textButton(
                                        onClick = clickable(id = "$ADD$amount"),
                                        labelContent = { text("+$amount".layoutString, typography = Typography.LABEL_MEDIUM) },
                                        modifier = LayoutModifier.contentDescription("Add $amount kcal"),
                                        width = expand(), height = expand(),
                                        colors = ButtonColors(containerColor = SAND.argb, labelColor = INK.argb),
                                    )
                                }
                            }
                        },
                    ).build()
            },
            bottomSlot = undoable?.let { last -> { undoButton(last) } },
        )
    }

    private companion object {
        const val ADD = "add:"
    }
}

/** The start of the ID of a tap on [undoButton]. What follows is the ID of the entry. */
internal const val UNDO = "undo:"
internal const val FRESH_MILLIS = 10 * 60_000L

internal fun MaterialScope.undoButton(last: QuickAdd): LayoutElement =
    textEdgeButton(onClick = clickable(id = "$UNDO${last.id}"), colors = filledTonalButtonColors(), labelContent = { text("Undo ${last.kcal}".layoutString) })
