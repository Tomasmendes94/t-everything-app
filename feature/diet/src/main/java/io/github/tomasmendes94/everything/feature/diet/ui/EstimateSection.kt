package io.github.tomasmendes94.everything.feature.diet.ui

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import io.github.tomasmendes94.everything.core.ui.ButtonIcon
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.PictureShape
import io.github.tomasmendes94.everything.core.ui.SecondButton
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.diet.data.MealPhotos

/** The photo of the meal, and what you want to tell the AI about it. */
@Composable
internal fun PhotoSection(vm: MealViewModel) {
    vm.photo?.let {
        Image(
            it.asImageBitmap(), contentDescription = "Photo of the meal", contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp).clip(PictureShape),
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

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondButton(
                enabled = !vm.estimating, modifier = Modifier.weight(1f),
                onClick = {
                    focus.clearFocus() // or the keyboard comes back over the photo
                    try {
                        camera.launch(photos.cameraFile)
                    } catch (_: ActivityNotFoundException) {
                        noCamera = true
                    }
                },
            ) {
                ButtonIcon(TIcons.Camera)
                Text("Take photo")
            }
            SecondButton(
                enabled = !vm.estimating, modifier = Modifier.weight(1f),
                onClick = {
                    focus.clearFocus()
                    picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                },
            ) {
                ButtonIcon(TIcons.Photo)
                Text("Choose photo")
            }
        }
        if (noCamera) Note(Tone.Bad, "This device has no camera app.")
    }
}
