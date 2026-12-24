package io.github.tomasmendes94.everything.feature.books.store

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream

private const val LONGEST_SIDE = 400

/** Small enough to reach the other device quickly. Null when it is not a picture. */
internal fun smallCover(jpeg: ByteArray): ByteArray? {
    val full = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: return null
    val scale = LONGEST_SIDE.toFloat() / maxOf(full.width, full.height)
    val small = if (scale >= 1) full else Bitmap.createScaledBitmap(
        full, (full.width * scale).toInt().coerceAtLeast(1), (full.height * scale).toInt().coerceAtLeast(1), true,
    )
    return ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
}
