package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tomasmendes94.everything.core.ui.DropdownSelector
import io.github.tomasmendes94.everything.core.ui.LabeledRow
import io.github.tomasmendes94.everything.feature.diet.MealRef
import io.github.tomasmendes94.everything.feature.diet.data.Coach
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.MealPhotos
import io.github.tomasmendes94.everything.feature.diet.data.Slot

private const val SUGGESTIONS = 8

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MealScreen(repository: DietRepository, photos: MealPhotos, coach: Coach, ref: MealRef, onDone: () -> Unit) {
    val vm = viewModel { MealViewModel(repository, photos, coach, ref) }
    val saved = collected(Unit) { repository.saved }.orEmpty()
    val today = rememberToday()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(if (ref.planned) (if (ref.id == null) "Plan a meal" else "Planned meal") else (if (ref.id == null) "Log a meal" else "Logged meal"))
                        Text(ref.date.relative(today), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    if (ref.id != null) TextButton(onClick = { vm.delete(); onDone() }) { Text("Delete") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp).widthIn(max = 640.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DropdownSelector(
                "Meal", vm.slot, Slot.entries, display = { it.title }, onSelect = { vm.slot = it }, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                vm.name, { vm.name = it }, Modifier.fillMaxWidth(), label = { Text("What") }, maxLines = 4,
                supportingText = { Text("Short is fine: 200g chicken, rice, 1 egg") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            EstimateSection(vm, photos, withPhoto = !ref.planned)
            val suggestions = saved.filter { it.name.contains(vm.name.trim(), ignoreCase = true) && it.name != vm.name }.take(SUGGESTIONS)
            if (suggestions.isNotEmpty()) {
                Text("Saved meals", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestions.forEach { meal ->
                        SuggestionChip(onClick = { vm.fill(meal) }, label = { Text(listOfNotNull(meal.name, meal.kcal?.let(::kcalText)).joinToString(" · ")) })
                    }
                }
            }
            if (vm.foods.isEmpty()) {
                NumberField("Calories (kcal)", vm.kcal, { vm.kcal = it }, Modifier.fillMaxWidth())
            } else {
                vm.foods.forEach { food -> FoodRow(food, onRemove = { vm.foods.remove(food) }) }
                Text("Total: ${kcalText(vm.total)}", style = MaterialTheme.typography.titleMedium)
                vm.range?.let {
                    val why = if (vm.hasPhotoEstimate) "A photo does not show hidden oil or how deep the plate is" else "Amounts you left out are a guess"
                    Text("${rangeText(it)}. $why, so correct what you know.", style = MaterialTheme.typography.bodySmall)
                }
                if (vm.hasPhotoEstimate) {
                    LabeledRow("I weighed the food", supporting = "Correct the grams first. T uses this meal to check the estimates.") {
                        Switch(vm.weighed, { vm.weighed = it })
                    }
                }
            }
            TextButton(onClick = vm::addFood) { Text(if (vm.foods.isEmpty()) "Enter each food separately" else "Add a food") }
            LabeledRow("Keep to use again", supporting = "It appears here the next time you log or plan a meal.") {
                Switch(vm.keep, { vm.keep = it })
            }
            Button(onClick = { vm.save(); onDone() }, enabled = vm.canSave, modifier = Modifier.fillMaxWidth()) { Text("Save") }
        }
    }
}

@Composable
private fun FoodRow(food: FoodForm, onRemove: () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                food.name, { food.name = it }, Modifier.weight(1f), label = { Text("Food") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            IconButton(onClick = onRemove) { Icon(Icons.Default.Clear, contentDescription = "Remove ${food.name}") }
        }
        Row(Modifier.padding(end = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("Grams", food.grams, food::typeGrams, Modifier.weight(1f))
            NumberField("kcal", food.kcal, food::typeKcal, Modifier.weight(1f))
        }
    }
}

@Composable
internal fun NumberField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) = OutlinedTextField(
    value, { text -> onChange(text.filter(Char::isDigit).take(5)) }, modifier, label = { Text(label) }, singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
)
