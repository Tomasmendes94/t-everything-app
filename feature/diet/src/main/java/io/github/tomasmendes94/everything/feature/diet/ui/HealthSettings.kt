package io.github.tomasmendes94.everything.feature.diet.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.tomasmendes94.everything.core.data.Days
import io.github.tomasmendes94.everything.core.ui.ChoiceChip
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.core.ui.StatusRow
import io.github.tomasmendes94.everything.feature.diet.data.DietRepository
import io.github.tomasmendes94.everything.feature.diet.data.HealthReader
import io.github.tomasmendes94.everything.feature.diet.data.Profile
import io.github.tomasmendes94.everything.feature.diet.domain.PhotoCheck
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable
internal fun HealthConnectSection(health: HealthReader) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var access by remember { mutableStateOf<HealthReader.Access?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scope.launch { access = health.access() } }
    val request = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        scope.launch { access = health.access() }
    }
    // A tablet has nothing to measure, so there it is no problem that T cannot read it.
    val isTablet = LocalConfiguration.current.smallestScreenWidthDp >= 600
    SectionCard("Steps, exercise and calories burned") {
        Text(
            if (isTablet) "They come from your phone, where T reads them from Health Connect. There is nothing to set up here."
            else "T reads them from Health Connect on this phone, and your tablet shows the same figures.",
        )
        access?.takeIf { !isTablet || it == HealthReader.Access.ALLOWED }?.let { current ->
            StatusRow(
                ok = current == HealthReader.Access.ALLOWED,
                label = "Health Connect",
                problem = if (current == HealthReader.Access.NOT_INSTALLED) "Not on this device, or too old." else "T may not read it yet.",
                fix = {
                    if (current == HealthReader.Access.NOT_INSTALLED) {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, HealthReader.STORE_PAGE.toUri()))
                        } catch (_: ActivityNotFoundException) {
                            // No Play Store on this device, so there is nothing to offer.
                        }
                    } else {
                        request.launch(health.wanted)
                    }
                },
            )
        }
    }
}

@Composable
internal fun ProfileSection(profile: Profile, repository: DietRepository) {
    var height by rememberSaveable(profile) { mutableStateOf(profile.heightCm?.toString().orEmpty()) }
    var birthYear by rememberSaveable(profile) { mutableStateOf(profile.birthYear?.toString().orEmpty()) }
    var male by rememberSaveable(profile) { mutableStateOf(profile.male) }
    val typed = Profile(height.toIntOrNull(), birthYear.toIntOrNull(), male)
    val valid = typed.heightCm in 100..250 && typed.birthYear in 1900..LocalDate.now().year && male != null
    SectionCard("About you") {
        Text("Only used to estimate the calories you burn on days when no app measured them.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("Height (cm)", height, { height = it }, Modifier.weight(1f))
            NumberField("Birth year", birthYear, { birthYear = it }, Modifier.weight(1f))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(male == true, { male = true }, "Male")
            ChoiceChip(male == false, { male = false }, "Female")
        }
        SecondButton(onClick = { repository.setProfile(typed) }, enabled = valid && typed != profile) { Text("Save") }
    }
}

/** The buttons of the Calories tile on the watch. */
@Composable
internal fun QuickAddSection(quickAdds: List<Int>, repository: DietRepository) {
    var texts by rememberSaveable(quickAdds) { mutableStateOf(quickAdds.map(Int::toString)) }
    val typed = texts.mapNotNull { text -> text.toIntOrNull()?.takeIf { it in 1..5000 } }
    SectionCard("Buttons on your watch") {
        Text("What a tap on the Calories tile adds, in kcal.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            texts.forEachIndexed { i, text ->
                NumberField("Button ${i + 1}", text, { new -> texts = texts.toMutableList().also { it[i] = new } }, Modifier.weight(1f))
            }
        }
        SecondButton(onClick = { repository.setQuickAdds(typed) }, enabled = typed.size == texts.size && typed != quickAdds) { Text("Save") }
    }
}

/** How good the photo estimates are, from the meals you weighed. */
@Composable
internal fun PhotoCheckSection(repository: DietRepository) {
    val today = rememberToday()
    val meals = collected(today) { repository.eaten(Days(today.minusDays(60), today)) } ?: return
    val check = remember(meals) { PhotoCheck.of(meals) }
    SectionCard("How good are the photo estimates?") {
        if (check == null) {
            Text("Weigh the food of about 10 meals: take the photo, correct the grams, and turn on \"I weighed the food\". T then compares the estimates.")
        } else {
            Text(
                "${check.meals} of 10 weighed meals in the last 60 days. In total the estimates are ${check.totalText()}. " +
                    "A single meal is off by ${check.typicalPercent}% on average.",
            )
        }
    }
}

private fun PhotoCheck.totalText() = when {
    totalPercent > 0 -> "$totalPercent% too high"
    totalPercent < 0 -> "${-totalPercent}% too low"
    else -> "right"
}
