package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import io.github.tomasmendes94.everything.feature.diet.data.Food
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FoodFormTest {
    @Test
    fun `the screen notices calories that are typed`() {
        val form = FoodForm(Food("Rice"))
        val shown by derivedStateOf { form.toFood().kcal }
        assertNull(shown)
        form.typeGrams("150")
        form.typeKcal("195")
        assertEquals(195, shown)
    }

    @Test
    fun `other grams change the calories with them, also when typed digit by digit`() {
        val form = FoodForm(Food("Rice", grams = 150, kcal = 195))
        listOf("", "3", "30", "300").forEach(form::typeGrams)
        assertEquals("390", form.kcal)
        assertEquals(390, form.toFood().kcal)
    }

    @Test
    fun `other grams take the AI's count out of the name`() {
        val form = FoodForm(Food("Bread rolls (2 × 70 g)", grams = 140, kcal = 380))
        form.typeGrams("140")
        assertEquals("Bread rolls (2 × 70 g)", form.name)
        form.typeGrams("100")
        assertEquals("Bread rolls", form.name)
    }
}
