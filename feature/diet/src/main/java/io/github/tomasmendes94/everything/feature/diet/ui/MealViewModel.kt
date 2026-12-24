package io.github.tomasmendes94.everything.feature.diet.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tomasmendes94.everything.core.ai.AiException
import io.github.tomasmendes94.everything.core.data.Days
import io.github.tomasmendes94.everything.feature.diet.MealRef
import io.github.tomasmendes94.everything.feature.diet.data.Coach
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.Food
import io.github.tomasmendes94.everything.feature.diet.data.Meal
import io.github.tomasmendes94.everything.feature.diet.data.MealPhotos
import io.github.tomasmendes94.everything.feature.diet.domain.newMealId
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** One food as it is being typed. */
internal class FoodForm(food: Food = Food("")) {
    // State, because the total on the screen is added up from it.
    private var current by mutableStateOf(food)

    /** The last amount with calories you or the AI gave: another weight is worked out from it. */
    private var reference = food
    var name by mutableStateOf(food.name)
    var grams by mutableStateOf(food.grams?.toString().orEmpty())
        private set
    var kcal by mutableStateOf(food.kcal?.toString().orEmpty())
        private set

    fun typeGrams(text: String) {
        grams = text
        val typed = text.toIntOrNull()
        if (typed == null || reference.kcal == null || (reference.grams ?: 0) == 0) {
            current = current.copy(grams = typed)
            if (typed != null) reference = current
        } else {
            current = reference.withGrams(typed)
            kcal = current.kcal?.toString().orEmpty()
        }
    }

    /** Your own figure, so it no longer has a range. */
    fun typeKcal(text: String) {
        kcal = text
        current = current.copy(kcal = text.toIntOrNull(), low = null, high = null)
        reference = current
    }

    fun toFood() = current.copy(name = name.trim())
}

/** The meal being entered or changed. */
internal class MealViewModel(
    private val repository: DietRepository,
    private val photos: MealPhotos,
    private val coach: Coach,
    val ref: MealRef,
) : ViewModel() {
    private var original: Meal? = null
    var loaded by mutableStateOf(ref.id == null)
        private set
    var slot by mutableStateOf(ref.slot)
    var name by mutableStateOf("")
    var kcal by mutableStateOf("")
    val foods = mutableStateListOf<FoodForm>()
    var keep by mutableStateOf(false)
    var weighed by mutableStateOf(false)

    /** Photos stay on the device that took them, so a meal from the other device has none here. */
    var photo by mutableStateOf<Bitmap?>(null)
        private set
    private var photoJpeg by mutableStateOf<ByteArray?>(null)
    var note by mutableStateOf("")
    var estimating by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)
        private set
    val fromPhoto: Boolean get() = photoJpeg != null

    /** The foods are the AI's, so it may replace them. Ones you typed yourself it leaves alone. */
    private var foodsFromAi by mutableStateOf(false)
    val offersEstimate: Boolean get() = fromPhoto || foods.isEmpty() || foodsFromAi
    val canEstimate: Boolean get() = !estimating && (fromPhoto || name.isNotBlank())
    private var estimate by mutableStateOf<Int?>(null)
    val hasPhotoEstimate: Boolean get() = estimate != null
    val hasEstimate: Boolean get() = hasPhotoEstimate || foodsFromAi

    val total: Int? get() = toMeal().kcal
    val range: IntRange? get() = toMeal().range
    val canSave: Boolean get() = loaded && (name.isNotBlank() || kcal.isNotBlank() || foods.any { it.name.isNotBlank() })

    init {
        if (ref.id != null) viewModelScope.launch {
            val day = Days(ref.date, ref.date)
            val meals = (if (ref.planned) repository.planned(day) else repository.eaten(day)).filterNotNull().first()
            original = meals.firstOrNull { it.id == ref.id }?.also {
                fill(it)
                weighed = it.weighed
                estimate = it.estimate
            }
            if (!ref.planned) photo = photos.load(ref.id)
            loaded = true
        }
    }

    /** Takes over a saved meal, or the one being changed. */
    fun fill(meal: Meal) {
        name = meal.name
        kcal = meal.ownKcal?.toString().orEmpty()
        foods.clear()
        foods += meal.foods.map(::FoodForm)
        foodsFromAi = meal.foods.any { it.low != null }
    }

    fun usePhoto(source: Uri) = viewModelScope.launch {
        problem = null
        val jpeg = photos.read(source)
        if (jpeg == null) {
            problem = "That photo could not be read."
        } else {
            photoJpeg = jpeg
            photo = photos.decode(jpeg)
        }
    }

    /** Fills in the foods the AI sees in the photo, or reads in what you typed. You correct it and then save. */
    fun estimate() {
        val jpeg = photoJpeg
        viewModelScope.launch {
            estimating = true
            problem = null
            try {
                val answer = if (jpeg != null) coach.estimateMeal(jpeg, note) else coach.estimateMeal(name)
                if (answer.foods.isEmpty()) {
                    problem = if (jpeg != null) "The AI sees no food in this photo." else "The AI finds no food in what you typed."
                } else {
                    if (name.isBlank()) name = answer.name
                    kcal = ""
                    foods.clear()
                    foods += answer.foods.map(::FoodForm)
                    foodsFromAi = true
                    // Only photos are checked against the meals you weigh.
                    estimate = if (jpeg != null) answer.foods.sumOf { it.kcal ?: 0 } else null
                }
            } catch (e: AiException) {
                problem = e.message
            } finally {
                estimating = false
            }
        }
    }

    fun addFood() {
        // What was typed for the whole meal would no longer count, so it becomes the first food.
        val whole = kcal.toIntOrNull()
        if (foods.isEmpty() && whole != null) foods += FoodForm(Food(name, kcal = whole))
        foods += FoodForm()
        kcal = ""
    }

    fun save() {
        val meal = toMeal()
        if (ref.planned) repository.savePlanned(meal) else repository.saveEaten(meal)
        photoJpeg?.let { photos.save(meal.id, it) }
        if (keep) repository.saveForReuse(meal)
    }

    fun delete() {
        val id = ref.id ?: return
        if (ref.planned) repository.deletePlanned(id) else {
            repository.deleteEaten(id)
            photos.delete(id)
        }
    }

    private val newId = newMealId(ref.date)

    private fun toMeal(): Meal {
        val foods = foods.map { it.toFood() }.filter { it.name.isNotEmpty() || it.kcal != null }
            .map { if (it.name.isEmpty()) it.copy(name = "Food") else it }
        return Meal(
            id = ref.id ?: newId,
            date = ref.date,
            slot = slot,
            name = name.trim().replace(Regex("\\s*\\n\\s*"), ", ").ifEmpty { foods.joinToString { it.name } }.ifEmpty { slot.title },
            ownKcal = kcal.toIntOrNull(),
            foods = foods,
            estimate = estimate,
            weighed = weighed && estimate != null,
            added = original?.added ?: System.currentTimeMillis(),
        )
    }
}
