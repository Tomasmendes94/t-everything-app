package io.github.tomasmendes94.everything.wear

import android.content.ComponentName
import androidx.wear.protolayout.ActionBuilders.launchAction
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.Spacer
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.protolayout.material3.ButtonDefaults.filledTonalButtonColors
import androidx.wear.protolayout.material3.ButtonColors
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.button
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textEdgeButton
import androidx.wear.protolayout.modifiers.LayoutModifier
import androidx.wear.protolayout.modifiers.clickable
import androidx.wear.protolayout.modifiers.contentDescription
import androidx.wear.protolayout.types.argb
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.Material3TileService
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import io.github.tomasmendes94.everything.core.watch.WatchMeal
import java.time.LocalDateTime

/** The saved meals that fit the time of day. A tap logs one, and the others are in [MealsActivity]. */
class MealsTile : Material3TileService(allowDynamicTheme = false, defaultColorScheme = TileColors) {
    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile {
        val phone = watchT.phone
        // Set only in the request that the tap itself causes.
        val tapped = requestParams.currentState.lastClickableId
        when {
            tapped.startsWith(EAT) -> phone.diary.value.day?.meals?.firstOrNull { it.id == tapped.removePrefix(EAT) }?.let(phone::add)
            tapped.startsWith(UNDO) -> phone.undo(tapped.removePrefix(UNDO))
        }
        phone.askForNews()
        return Tile.Builder()
            .setTileTimeline(Timeline.fromLayoutElement(layout(phone.diary.value, LocalDateTime.now())))
            // Undo goes away by itself, and other meals fit later in the day.
            .setFreshnessIntervalMillis(FRESH_MILLIS)
            .build()
    }

    private fun MaterialScope.layout(diary: Diary, now: LocalDateTime): LayoutElement {
        val meals = diary.meals(now.hour)
        val undoable = diary.undoable(now)
        return primaryLayout(
            titleSlot = {
                val eaten = if (diary.day == null) "" else " · ${kcal(diary.eaten(now.toLocalDate()))} kcal"
                text("Log a meal$eaten".layoutString, color = colorScheme.onSurfaceVariant)
            },
            mainSlot = {
                if (meals.isEmpty()) {
                    text((if (diary.day == null) "Open T on your phone" else NO_MEALS).layoutString, typography = Typography.BODY_MEDIUM, maxLines = 4)
                } else {
                    Column.Builder().setWidth(expand()).setHeight(expand()).apply {
                        meals.take(FITTING).forEachIndexed { i, meal ->
                            if (i > 0) addContent(Spacer.Builder().setHeight(dp(4f)).build())
                            addContent(mealButton(meal))
                        }
                    }.build()
                }
            },
            bottomSlot = when {
                undoable != null -> { { undoButton(undoable) } }
                meals.size > FITTING -> {
                    {
                        textEdgeButton(
                            onClick = clickable(launchAction(ComponentName(this@MealsTile, MealsActivity::class.java))),
                            colors = filledTonalButtonColors(), labelContent = { text("All meals".layoutString) },
                        )
                    }
                }
                else -> null
            },
        )
    }

    private fun MaterialScope.mealButton(meal: WatchMeal) = button(
        onClick = clickable(id = "$EAT${meal.id}"),
        labelContent = { text(meal.name.layoutString, typography = Typography.LABEL_MEDIUM, maxLines = 1) },
        secondaryLabelContent = { text("+${kcal(meal.kcal)} kcal".layoutString, typography = Typography.BODY_SMALL) },
        colors = ButtonColors(containerColor = SAND.argb, labelColor = INK.argb, secondaryLabelColor = AMBER.argb),
        modifier = LayoutModifier.contentDescription("Log ${meal.name}, ${meal.kcal} kcal"),
        width = expand(), height = expand(),
    )

    private companion object {
        const val EAT = "eat:"

        /** As many as fit with room for a finger. */
        const val FITTING = 2
    }
}

internal const val NO_MEALS = "Turn on \"Keep to use again\" when you enter a meal on your phone"
