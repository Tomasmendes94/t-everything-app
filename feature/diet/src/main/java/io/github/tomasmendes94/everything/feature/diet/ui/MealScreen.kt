package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tomasmendes94.everything.core.ui.ChoiceChip
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.core.ui.OnSoft
import io.github.tomasmendes94.everything.core.ui.SheetColumn
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.feature.diet.MealRef
import io.github.tomasmendes94.everything.feature.diet.data.Coach
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.Estimates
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
        Tint.Health, onBack = onDone, subtitle = ref.date.relative(today),
        actions = { if (ref.id != null) TextButton(onClick = { vm.delete(); onDone() }) { Text("Delete") } },
        bottomBar = { MealBar(vm, onEstimate = ::estimate, onSave = ::save) },
    ) {
        SheetColumn {
                WhatField(vm, startHere = ref.id == null, onEstimate = ::estimate, onSave = ::save)
                if (vm.needsEstimate && !vm.fromPhoto) {
                    val fitting = suggestions(saved, vm.name, vm.slot)
                    if (fitting.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(fitting, key = { it.id }) { meal ->
                            SuggestionChip(
                                onClick = { focus.clearFocus(); vm.fill(meal) }, enabled = !vm.estimating,
                                label = { Text(listOfNotNull(meal.name, meal.kcal?.let(::kcalText)).joinToString(" · "), maxLines = 1) },
                            )
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Slot.entries.forEach { ChoiceChip(vm.slot == it, { vm.slot = it }, it.title) }
                }
                PhotoSection(vm)
                if (vm.foods.isNotEmpty()) FoodList(vm)
                if (!ref.planned) PhotoButtons(vm, photos)
                if (vm.foods.isEmpty()) {
                    NumberField(
                        "Calories, if you know them", vm.kcal, { vm.kcal = it }, Modifier.fillMaxWidth(),
                        enabled = !vm.estimating, onDone = { focus.clearFocus() },
                    )
                    TextButton(onClick = vm::addFood, enabled = !vm.estimating) { Text("Enter each food separately") }
                }
                LabeledRow("Keep to use again", supporting = "It appears here the next time you log or plan a meal.") {
                    Switch(vm.keep, { vm.keep = it })
                }
        }
    }
}

@Composable
private fun WhatField(vm: MealViewModel, startHere: Boolean, onEstimate: () -> Unit, onSave: () -> Unit) {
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
        label = { Text("What") }, maxLines = 4,
        supportingText = if (vm.needsEstimate) ({ Text("Short is fine: 200g chicken, rice, 1 egg") }) else null,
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
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        vm.foods.forEachIndexed { index, food ->
            val shape = groupShape(index, vm.foods.size)
            if (food === vm.openFood) {
                Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainer) {
                    OnSoft { FoodFields(food, enabled = !vm.estimating, onClose = { vm.openFood = null }, onRemove = { vm.remove(food) }) }
                }
            } else {
                GroupRow(shape, onClick = { if (!vm.estimating) vm.openFood = food }) {
                    Text(food.name.ifBlank { "Food" }.countInOnePiece(), Modifier.weight(1f))
                    if (food.grams.isNotBlank()) Text("${food.grams} g", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (food.kcal.isNotBlank()) Text(kcalText(food.kcal.toInt()), style = MaterialTheme.typography.titleMedium) else Text("No calories", color = MaterialTheme.colorScheme.error)
                    Icon(Icons.Default.Edit, contentDescription = null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (vm.range != null) {
            Text(
                if (vm.hasPhotoEstimate) "A photo does not show hidden oil or how deep the plate is, so correct what you know."
                else "Amounts you left out are a guess, so correct what you know.",
                Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = vm::addFood, enabled = !vm.estimating) { Text("Add a food") }
        if (vm.hasPhotoEstimate) {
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
    Column(Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TTextField(
                food.name, { food.name = it }, Modifier.weight(1f).then(if (isNew) Modifier.focusRequester(start) else Modifier),
                label = { Text("Food") }, singleLine = true, enabled = enabled,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
            )
            IconButton(onClick = onRemove) { Icon(Icons.Default.Clear, contentDescription = "Remove ${food.name}") }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(
                "Grams", food.grams, food::typeGrams, Modifier.weight(1f).then(if (isNew) Modifier else Modifier.focusRequester(start)), enabled,
                // With calories to go by, other grams are all it takes.
                onDone = if (isNew) null else ::close,
            )
            NumberField("kcal", food.kcal, food::typeKcal, Modifier.weight(1f), enabled, onDone = ::close)
            IconButton(onClick = ::close) { Icon(Icons.Default.Check, contentDescription = "Done with ${food.name}") }
        }
    }
}

/** What it comes to and the next step, always in sight: above the keyboard, or at the bottom. */
@Composable
private fun MealBar(vm: MealViewModel, onEstimate: () -> Unit, onSave: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 12.dp) {
        Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)), contentAlignment = Alignment.Center) {
            Column(
                Modifier.widthIn(max = FORM_WIDTH).fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                vm.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (vm.waiting) Text("T is working out the calories. You can leave this screen.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                val total = vm.total
                val open = vm.foodsWithoutKcal
                if (total != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Total: ${kcalText(total)}", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                        vm.range?.let { Text("${number(it.first)}–${number(it.last)}", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                } else if (open.isNotEmpty()) {
                    Text("No total yet, without the calories of: ${open.joinToString { it.name.ifBlank { "a food" } }}")
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 54.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (vm.estimating) {
                        CircularProgressIndicator(Modifier.size(24.dp))
                        Text(if (vm.fromPhoto) "Looking at your photo…" else "Working it out…", Modifier.weight(1f))
                        // The answer then comes to the saved meal.
                        Button(onClick = onSave, enabled = vm.canSave, modifier = Modifier.height(54.dp)) { Text("Save") }
                    } else if (vm.needsEstimate) {
                        FilledTonalButton(onClick = onEstimate, enabled = vm.canEstimate, modifier = Modifier.weight(1f).height(54.dp)) { Text("Estimate first") }
                        Button(onClick = onSave, enabled = vm.canSave, modifier = Modifier.weight(1f).height(54.dp)) { Text("Save") }
                    } else {
                        if (vm.offersNewEstimate) {
                            FilledTonalButton(onClick = onEstimate, modifier = Modifier.weight(1f).height(54.dp)) { Text(if (vm.hasEstimate) "Estimate again" else "Estimate calories") }
                        }
                        Button(onClick = onSave, enabled = vm.canSave, modifier = Modifier.weight(1f).height(54.dp)) { Text("Save") }
                    }
                }
            }
        }
    }
}
