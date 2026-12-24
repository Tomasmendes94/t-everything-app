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

/** How many the AI counted, at the end of a food's name: "Bread rolls (2 × 70 g)". */
private val COUNT = Regex("""\s*\(\d+\s*[x×]\s*\d+\s*g\)$""")

/** For the screen: the count goes to the next line as a whole, or not at all. */
internal fun String.countInOnePiece() = replace(COUNT) { " " + it.value.trim().replace(' ', '\u00A0') }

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
        if (text != grams) name = name.replace(COUNT, "") // it no longer adds up to the grams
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
    private val lastChange: LastChange,
    val ref: MealRef,
) : ViewModel() {
    private var original: Meal? = null
    var loaded by mutableStateOf(ref.id == null)
        private set
    var slot by mutableStateOf(ref.slot)
    var name by mutableStateOf("")
    var kcal by mutableStateOf("")
    val foods = mutableStateListOf<FoodForm>()

    /** The food whose fields are open. The others are one line each. */
    var openFood by mutableStateOf<FoodForm?>(null)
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

    /** The name the AI gave the meal. It is not sent back as if you had typed it. */
    private var nameFromAi by mutableStateOf<String?>(null)
    private val typedName: String get() = if (name == nameFromAi) "" else name.trim()

    /** What the foods were estimated from. Asking again about the same thing only costs you your corrections. */
    private var estimatedFrom by mutableStateOf<Any?>(null)
    private val source: Any get() = photoJpeg?.let { Triple(it, typedName, note.trim()) } ?: name.trim()
    val canEstimate: Boolean get() = !estimating && (fromPhoto || name.isNotBlank())

    /** Nothing counts yet, so an estimate is the next step. */
    val needsEstimate: Boolean get() = foods.isEmpty() && kcal.isBlank()

    /** There are calories already, but you changed what they were estimated from. */
    val offersNewEstimate: Boolean
        get() = !needsEstimate && canEstimate && source != estimatedFrom && (fromPhoto || (foodsFromAi && !hasPhotoEstimate))
    private var estimate by mutableStateOf<Int?>(null)
    val hasPhotoEstimate: Boolean get() = estimate != null
    val hasEstimate: Boolean get() = hasPhotoEstimate || foodsFromAi

    val total: Int? get() = toMeal().kcal
    val range: IntRange? get() = toMeal().range
    val foodsWithoutKcal: List<FoodForm> get() = foods.filter { it.kcal.isBlank() }
    val canSave: Boolean get() = loaded && !estimating && (name.isNotBlank() || kcal.isNotBlank() || foods.any { it.name.isNotBlank() })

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
        openFood = null
        foodsFromAi = meal.foods.any { it.low != null }
        estimatedFrom = meal.name.trim()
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
        if (!canEstimate) return
        val jpeg = photoJpeg
        val askedFrom = source
        estimating = true
        openFood = null
        viewModelScope.launch {
            problem = null
            try {
                val answer = if (jpeg != null) coach.estimateMeal(jpeg, typedName, note) else coach.estimateMeal(name)
                if (answer.foods.isEmpty()) {
                    problem = if (jpeg != null) "The AI sees no food in this photo." else "The AI finds no food in what you typed."
                } else {
                    if (name.isBlank()) {
                        name = answer.name
                        nameFromAi = answer.name
                    }
                    kcal = ""
                    foods.clear()
                    foods += answer.foods.map(::FoodForm)
                    foodsFromAi = true
                    estimatedFrom = askedFrom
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
        openFood = foods.last()
        kcal = ""
    }

    fun remove(food: FoodForm) {
        foods.remove(food)
        openFood = null
    }

    /** [saved] are the meals kept to use again: the one you just used comes first the next time. */
    fun save(saved: List<Meal>) {
        val meal = toMeal()
        if (ref.planned) repository.savePlanned(meal) else repository.saveEaten(meal)
        photoJpeg?.let { photos.save(meal.id, it) }
        if (keep) repository.saveForReuse(meal)
        else if (ref.id == null) saved.firstOrNull { it.name.equals(meal.name, ignoreCase = true) }?.let { repository.markUsed(it.id) }
    }

    fun delete() {
        val id = ref.id ?: return
        val meal = original
        if (ref.planned) {
            repository.deletePlanned(id)
            if (meal != null) lastChange.set("${meal.name}: deleted") { repository.savePlanned(meal) }
        } else {
            val jpeg = photos.jpeg(id)
            repository.deleteEaten(id)
            photos.delete(id)
            if (meal != null) lastChange.set("${meal.name}: deleted") {
                repository.saveEaten(meal)
                jpeg?.let { photos.save(id, it) }
            }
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
