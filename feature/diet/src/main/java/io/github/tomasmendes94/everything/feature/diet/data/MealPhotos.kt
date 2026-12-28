package io.github.tomasmendes94.everything.feature.diet.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.math.max

/**
 * Photos of meals. They stay on the device that took them. What is kept, and what goes to the AI, is a
 * reduced copy without the details a camera adds, such as the place.
 */
class MealPhotos(private val context: Context) {
    private val folder = File(context.filesDir, "meal_photos")

    /** Where the camera app puts its photo. Only one at a time, replaced by the next. */
    val cameraFile: Uri by lazy {
        val file = File(context.cacheDir, "camera/meal.jpg").apply { parentFile?.mkdirs() }
        FileProvider.getUriForFile(context, "${context.packageName}.photos", file)
    }

    /** The photo as a reduced JPEG, the right way up. Null if it cannot be read. */
    suspend fun read(source: Uri): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, source)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val scale = LONGEST_SIDE.toFloat() / max(info.size.width, info.size.height)
                if (scale < 1) decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
            }
            ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
        } catch (e: IOException) {
            Log.i("MealPhotos", "Unreadable photo", e)
            null
        }
    }

    suspend fun decode(jpeg: ByteArray): Bitmap? = withContext(Dispatchers.IO) { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) }

    /** Null when this device has no photo of the meal. */
    suspend fun load(mealId: String): Bitmap? = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file(mealId).path) }

    fun has(mealId: String): Boolean = file(mealId).exists()

    fun jpeg(mealId: String): ByteArray? = file(mealId).takeIf(File::exists)?.readBytes()

    fun save(mealId: String, jpeg: ByteArray) {
        folder.mkdirs()
        file(mealId).writeBytes(jpeg)
    }

    fun delete(mealId: String) {
        file(mealId).delete()
    }

    private fun file(mealId: String) = File(folder, "$mealId.jpg")

    private companion object {
        const val LONGEST_SIDE = 1280
    }
}
