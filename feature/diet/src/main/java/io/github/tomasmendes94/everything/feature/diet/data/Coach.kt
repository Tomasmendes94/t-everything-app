package io.github.tomasmendes94.everything.feature.diet.data

import io.github.tomasmendes94.everything.core.ai.Ai
import org.json.JSONObject
import java.util.Base64

data class MealEstimate(val name: String, val foods: List<Food>) {
    companion object {
        fun from(answer: JSONObject): MealEstimate {
            val foods = answer.getJSONArray("foods")
            return MealEstimate(
                answer.getString("name"),
                (0 until foods.length()).map(foods::getJSONObject).map {
                    Food(it.getString("name"), it.getInt("grams"), it.getInt("kcal"), it.getInt("low"), it.getInt("high"))
                },
            )
        }
    }
}

/** What this module asks the AI. */
class Coach(private val ai: Ai) {
    /** [summary] is from tipInput(). */
    suspend fun weeklyTip(summary: JSONObject): String = ai.ask("weekly-tip", summary).getString("tip")

    /** [typed] is what you call the meal. It can say how many you ate: "Two bifanas". */
    suspend fun estimateMeal(jpeg: ByteArray, typed: String, note: String): MealEstimate = MealEstimate.from(
        ai.ask(
            "meal-estimate",
            JSONObject().put("photo", Base64.getEncoder().encodeToString(jpeg)).put("typed", typed.trim()).put("note", note.trim()),
        ),
    )

    /** [typed] can be shorthand: "200g frango, arroz, 1 ovo". */
    suspend fun estimateMeal(typed: String): MealEstimate =
        MealEstimate.from(ai.ask("meal-estimate", JSONObject().put("typed", typed.trim())))
}
