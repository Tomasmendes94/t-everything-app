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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.feature.diet.data.MealPhotos
import kotlinx.coroutines.launch

/** The photo of the meal, and what you want to tell the AI about it. */
@Composable
internal fun PhotoSection(vm: MealViewModel) {
    vm.photo?.let {
        Image(
            it.asImageBitmap(), contentDescription = "Photo of the meal", contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp).clip(RoundedCornerShape(12.dp)),
        )
    }
    if (vm.fromPhoto) {
        TTextField(
            vm.note, { vm.note = it }, Modifier.fillMaxWidth(), enabled = !vm.estimating,
            label = { Text("Note for the AI (optional)") }, placeholder = { Text("Fried in butter, I ate two") },
        )
    }
}

@Composable
internal fun PhotoButtons(vm: MealViewModel, photos: MealPhotos) {
    var noCamera by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val camera = rememberLauncherForActivityResult(TakePicture()) { taken -> if (taken) vm.usePhoto(photos.cameraFile) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let(vm::usePhoto) }

    Column {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                enabled = !vm.estimating,
                onClick = {
                    focus.clearFocus() // or the keyboard comes back over the photo
                    try {
                        camera.launch(photos.cameraFile)
                    } catch (_: ActivityNotFoundException) {
                        noCamera = true
                    }
                },
            ) { Text("Take a photo") }
            FilledTonalButton(
                enabled = !vm.estimating,
                onClick = {
                    focus.clearFocus()
                    picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                },
            ) { Text("Choose a photo") }
        }
        if (noCamera) Text("This device has no camera app.", color = MaterialTheme.colorScheme.error)
    }
}
