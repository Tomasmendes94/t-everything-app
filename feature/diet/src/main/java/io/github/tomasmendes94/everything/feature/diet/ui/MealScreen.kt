package io.github.tomasmendes94.everything.feature.diet.ui

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tomasmendes94.everything.core.ui.ChoiceChip
import io.github.tomasmendes94.everything.core.ui.DangerButton
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.Go
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.core.ui.LinkButton
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.PrimaryButton
import io.github.tomasmendes94.everything.core.ui.QuietButton
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.feature.diet.MealRef
import io.github.tomasmendes94.everything.feature.diet.data.Coach
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.Estimates
import io.github.tomasmendes94.everything.feature.diet.data.Food
import io.github.tomasmendes94.everything.feature.diet.data.MealPhotos
import io.github.tomasmendes94.everything.feature.diet.data.Slot
import io.github.tomasmendes94.everything.feature.diet.domain.suggestions

/** The way through it for a new meal: type, and the keyboard's button saves. The calories follow by themselves. */
@Composable
internal fun MealScreen(repository: DietRepository, photos: MealPhotos, coach: Coach, estimates: Estimates, lastChange: LastChange, ref: MealRef, onDone: () -> Unit) {
    val vm = viewModel { MealViewModel(repository, photos, coach, estimates, lastChange, ref) }
    val saved = collected(Unit) { repository.saved }.orEmpty()
    val today = rememberToday()
    val focus = LocalFocusManager.current

    fun estimate() {
        focus.clearFocus() // makes room for the answer
        vm.estimate()
    }

    fun save() {
        vm.save(saved)
        onDone()
    }

    TScreen(
        if (ref.planned) (if (ref.id == null) "Plan a meal" else "Planned meal") else (if (ref.id == null) "Log a meal" else "Logged meal"),
        onBack = onDone, subtitle = listOf(ref.date.relative(today), ref.date.short()).distinct().joinToString(" · "),
        bottomBar = { MealBar(vm, onEstimate = ::estimate, onSave = ::save) },
    ) {
        SheetColumn {
            WhatField(vm, if (ref.planned) "What will you eat?" else "What did you eat?", startHere = ref.id == null, onEstimate = ::estimate, onSave = ::save)
            if (vm.needsEstimate && !vm.fromPhoto) {
                val fitting = suggestions(saved, vm.name, vm.slot)
                if (fitting.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(fitting, key = { it.id }) { meal ->
                        ChoiceChip(
                            selected = false, onClick = { if (!vm.estimating) { focus.clearFocus(); vm.fill(meal) } },
                            label = listOfNotNull(meal.name, meal.kcal?.let(::kcalText)).joinToString(" · "),
                        )
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Slot.entries.forEach { ChoiceChip(vm.slot == it, { vm.slot = it }, it.title) }
            }
            if (!ref.planned) {
                Rule()
                Text("Photo (optional)", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            }
            PhotoSection(vm)
            if (!ref.planned) PhotoButtons(vm, photos)
            if (vm.foods.isNotEmpty()) FoodList(vm)
            Column {
                if (vm.foods.isEmpty()) {
                    NumberField(
                        "Calories, if you know them", vm.kcal, { vm.kcal = it }, Modifier.fillMaxWidth().padding(bottom = 14.dp),
                        enabled = !vm.estimating, placeholder = "Leave empty to estimate", unit = "kcal", onDone = { focus.clearFocus() },
                    )
                    TRow(onClick = { if (!vm.estimating) vm.addFood() }) {
                        TwoLines("Enter each food separately", "The grams and calories of each", maxLines = 2)
                        Go()
                    }
                }
                Rule()
                LabeledRow("Keep to use again", supporting = "It appears here the next time you log or plan a meal.") {
                    Switch(vm.keep, { vm.keep = it })
                }
                if (ref.id != null) {
                    Rule()
                    DangerButton(onClick = { vm.delete(); onDone() }, Modifier.padding(top = 20.dp)) { Text("Delete meal") }
                }
            }
        }
    }
}

@Composable
private fun WhatField(vm: MealViewModel, question: String, startHere: Boolean, onEstimate: () -> Unit, onSave: () -> Unit) {
    val here = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    // Only once: not again after the screen was turned, or when you come back from the camera.
    var started by rememberSaveable { mutableStateOf(!startHere) }
    LaunchedEffect(Unit) {
        if (!started) here.requestFocus()
        started = true
    }
    TTextField(
        vm.name, { vm.name = it }, Modifier.fillMaxWidth().focusRequester(here), enabled = !vm.estimating,
        label = { Text(question) }, placeholder = { Text("200g chicken, rice, 1 egg") }, maxLines = 4,
        supportingText = if (vm.needsEstimate) ({ Text("Short is fine. T estimates the calories after you save.") }) else null,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = {
            when {
                vm.needsEstimate && vm.canEstimate && vm.canSave -> onSave()
                vm.offersNewEstimate -> onEstimate()
                else -> focus.clearFocus()
            }
        }),
    )
}

/** One line per food, so that the whole estimate can be checked at a glance. A tap opens a food to correct it. */
@Composable
private fun FoodList(vm: MealViewModel) {
    Column {
        vm.foods.forEach { food ->
            if (food === vm.openFood) {
                Rule()
                FoodFields(food, enabled = !vm.estimating, onClose = { vm.openFood = null }, onRemove = { vm.remove(food) })
            } else {
                TRow(onClick = { if (!vm.estimating) vm.openFood = food }) {
                    Text(food.name.ifBlank { "Food" }.countInOnePiece(), Modifier.weight(1f))
                    if (food.grams.isNotBlank()) Text("${food.grams} g", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (food.kcal.isNotBlank()) Text(kcalText(food.kcal.toInt()), style = MaterialTheme.typography.titleSmall) else Tag("No calories", Tone.Bad)
                    TIcon(TIcons.Edit, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Rule()
        if (vm.range != null) {
            Quiet(
                if (vm.hasPhotoEstimate) "A photo does not show hidden oil or how deep the plate is, so correct what you know."
                else "Amounts you left out are a guess, so correct what you know.",
                Modifier.padding(top = 8.dp),
            )
        }
        LinkButton("Add a food", vm::addFood, goes = false, icon = TIcons.Add, enabled = !vm.estimating)
        if (vm.hasPhotoEstimate) {
            Rule()
            LabeledRow("I weighed the food", supporting = "Correct the grams first. T uses this meal to check the estimates.") {
                Switch(vm.weighed, { vm.weighed = it })
            }
        }
    }
}

@Composable
private fun FoodFields(food: FoodForm, enabled: Boolean, onClose: () -> Unit, onRemove: () -> Unit) {
    val focus = LocalFocusManager.current
    val start = remember { FocusRequester() }
    // A food that is already there mostly needs another amount; a new one needs a name.
    val isNew = remember { food.name.isBlank() }
    LaunchedEffect(Unit) { start.requestFocus() }
    fun close() {
        focus.clearFocus()
        onClose()
    }
    Column(Modifier.padding(vertical = 12.dp), Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TTextField(
                food.name, { food.name = it }, Modifier.weight(1f).then(if (isNew) Modifier.focusRequester(start) else Modifier),
                label = { Text("Food") }, singleLine = true, enabled = enabled,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
            )
            IconAction(TIcons.Close, "Remove ${food.name}", onRemove, Modifier.padding(bottom = 4.dp))
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(
                "Grams", food.grams, food::typeGrams, Modifier.weight(1f).then(if (isNew) Modifier else Modifier.focusRequester(start)), enabled,
                // With calories to go by, other grams are all it takes.
                onDone = if (isNew) null else ::close,
            )
            NumberField("kcal", food.kcal, food::typeKcal, Modifier.weight(1f), enabled, onDone = ::close)
            IconAction(TIcons.Check, "Done with ${food.name}", ::close, Modifier.padding(bottom = 4.dp), MaterialTheme.colorScheme.primary)
        }
    }
}

/** What it comes to and the next step, always in sight: above the keyboard, or at the bottom. */
@Composable
private fun MealBar(vm: MealViewModel, onEstimate: () -> Unit, onSave: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)), horizontalAlignment = Alignment.CenterHorizontally) {
        Rule()
        Column(Modifier.widthIn(max = FORM_WIDTH).fillMaxWidth().padding(horizontal = GUTTER, vertical = 8.dp), Arrangement.spacedBy(4.dp)) {
            vm.problem?.let { Note(Tone.Bad, it) }
            if (vm.waiting) Quiet("T is working out the calories. You can leave this screen.")
            val total = vm.total
            val open = vm.foodsWithoutKcal
            if (total != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Total: ${kcalText(total)}", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    vm.range?.let { Quiet("${number(it.first)}–${number(it.last)}") }
                }
            } else if (open.isNotEmpty()) {
                Quiet("No total yet, without the calories of: ${open.joinToString { it.name.ifBlank { "a food" } }}")
            }
            if (vm.estimating) Row(Modifier.heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(24.dp))
                Text(if (vm.fromPhoto) "Looking at your photo…" else "Working it out…")
            }
            // While it estimates, the answer comes to the saved meal.
            PrimaryButton(onSave, Modifier.fillMaxWidth(), enabled = vm.canSave) { Text("Save meal") }
            if (vm.needsEstimate && !vm.estimating) QuietButton("Estimate before saving", onEstimate, Modifier.fillMaxWidth(), enabled = vm.canEstimate)
            else if (vm.offersNewEstimate) QuietButton(if (vm.hasEstimate) "Estimate again" else "Estimate calories", onEstimate, Modifier.fillMaxWidth())
        }
    }
}
