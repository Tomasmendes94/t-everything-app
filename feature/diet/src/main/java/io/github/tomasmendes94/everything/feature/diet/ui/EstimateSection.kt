package io.github.tomasmendes94.everything.feature.diet.ui

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.feature.diet.data.MealPhotos

/** Lets the AI fill in the foods, from what you typed or from a photo. A planned meal has no photo. */
@Composable
internal fun EstimateSection(vm: MealViewModel, photos: MealPhotos, withPhoto: Boolean) {
    var noCamera by remember { mutableStateOf(false) }
    val camera = rememberLauncherForActivityResult(TakePicture()) { taken -> if (taken) vm.usePhoto(photos.cameraFile) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let(vm::usePhoto) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        vm.photo?.let {
            Image(
                it.asImageBitmap(), contentDescription = "Photo of the meal", contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(RoundedCornerShape(12.dp)),
            )
        }
        if (!vm.fromPhoto && vm.offersEstimate) EstimateButton(vm, "Working it out…")
        if (withPhoto) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                enabled = !vm.estimating,
                onClick = {
                    try {
                        camera.launch(photos.cameraFile)
                    } catch (_: ActivityNotFoundException) {
                        noCamera = true
                    }
                },
            ) { Text("Take a photo") }
            OutlinedButton(
                enabled = !vm.estimating,
                onClick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
            ) { Text("Choose a photo") }
        }
        if (vm.fromPhoto) {
            OutlinedTextField(
                vm.note, { vm.note = it }, Modifier.fillMaxWidth(), enabled = !vm.estimating,
                label = { Text("Note for the AI (optional)") }, placeholder = { Text("Fried in butter") },
            )
            EstimateButton(vm, "Looking at your photo…")
        }
        val problem = vm.problem ?: "This device has no camera app.".takeIf { noCamera }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun EstimateButton(vm: MealViewModel, busy: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = vm::estimate, enabled = vm.canEstimate) { Text(if (vm.hasEstimate) "Estimate again" else "Estimate calories") }
        if (vm.estimating) {
            CircularProgressIndicator(Modifier.size(24.dp))
            Text(busy)
        }
    }
}
