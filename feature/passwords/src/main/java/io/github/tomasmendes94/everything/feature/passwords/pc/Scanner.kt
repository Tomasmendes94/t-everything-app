package io.github.tomasmendes94.everything.feature.passwords.pc

import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BinaryBitmap
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import io.github.tomasmendes94.everything.feature.passwords.ui.Problem
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation

/** What the camera sees, until this leaves the screen. Calls [onText] for every picture with a QR code in it. No picture is kept. */
@Composable
internal fun Scanner(onText: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val tell by rememberUpdatedState(onText)
    var problem by remember { mutableStateOf<String?>(null) }
    // A view that is a part of the window, so that it has round corners too.
    val view = remember { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    LaunchedEffect(lifecycle) {
        val worker = Executors.newSingleThreadExecutor()
        var stop = {}
        var over = false
        try {
            val cameras = ProcessCameraProvider.awaitInstance(context)
            val camera = listOf(CameraSelector.DEFAULT_BACK_CAMERA, CameraSelector.DEFAULT_FRONT_CAMERA).firstOrNull(cameras::hasCamera)
            if (camera == null) {
                problem = "T found no camera on this device."
                return@LaunchedEffect
            }
            val preview = Preview.Builder().build().apply { surfaceProvider = view.surfaceProvider }
            // The usual 640 x 480 is little for a code with this much in it.
            val size = ResolutionSelector.Builder()
                .setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
            val analysis = ImageAnalysis.Builder().setResolutionSelector(size).build()
            analysis.setAnalyzer(worker) { image ->
                val text = image.use { readQr(it.brightness()) }
                if (text != null) context.mainExecutor.execute { if (!over) tell(text) }
            }
            stop = { cameras.unbind(preview, analysis) }
            cameras.bindToLifecycle(lifecycle, camera, preview, analysis)
            awaitCancellation()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { // the camera of each device fails in its own way
            problem = "The camera does not work now. Is another app using it?"
        } finally {
            over = true
            stop()
            worker.shutdown()
        }
    }
    if (problem == null) AndroidView({ view }, modifier) else Problem(problem)
}

/** The first plane of a camera picture is its brightness, and that is all a QR code needs. */
private fun ImageProxy.brightness(): LuminanceSource {
    val plane = planes[0]
    // The last line can be shorter than the others.
    val bytes = ByteArray(plane.rowStride * height)
    plane.buffer.get(bytes, 0, minOf(bytes.size, plane.buffer.remaining()))
    return PlanarYUVLuminanceSource(bytes, plane.rowStride, height, 0, 0, width, height, false)
}

/** Null when there is no QR code in it, or not a whole one. */
internal fun readQr(picture: LuminanceSource): String? = try {
    QRCodeReader().decode(BinaryBitmap(HybridBinarizer(picture))).text
} catch (_: ReaderException) {
    null
}
