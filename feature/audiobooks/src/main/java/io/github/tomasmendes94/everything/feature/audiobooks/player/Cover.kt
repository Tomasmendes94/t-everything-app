package io.github.tomasmendes94.everything.feature.audiobooks.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.Palette
import io.github.tomasmendes94.everything.core.ui.PictureShape
import io.github.tomasmendes94.everything.feature.audiobooks.R
import io.github.tomasmendes94.everything.feature.audiobooks.library.Audiobook
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The cover, or a drawing. For a screen reader it is nothing: the title is always next to it. */
@Composable
internal fun Cover(book: Audiobook, size: Dp, modifier: Modifier = Modifier) {
    val pixels = with(LocalDensity.current) { size.roundToPx() }
    val shown by produceState(Shown(book.cover?.let { covers.get("$it|$pixels") }, isRead = book.cover == null), book.cover, pixels) {
        value = Shown(book.cover?.let { path -> withContext(Dispatchers.IO) { loadCover(path, pixels) } }, isRead = true)
    }
    Box(modifier.size(size).clip(PictureShape).background(Palette.Sky).clearAndSetSemantics {}) {
        val picture = shown.picture
        if (picture != null) Image(picture.asImageBitmap(), contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else if (shown.isRead) Jacket(book)
    }
}

private class Shown(val picture: Bitmap?, val isRead: Boolean)

/** The top of the player on a phone: the drawing as wide as the screen, or the whole of the real cover. */
@Composable
internal fun CoverBand(book: Audiobook, height: Dp) =
    Box(Modifier.fillMaxWidth().height(height).background(Palette.Sky).clearAndSetSemantics {}, Alignment.TopCenter) {
        if (book.cover == null) Jacket(book) else Cover(book, height - 20.dp)
    }

/** For a book without a cover: always the same drawing for the same title. */
@Composable
private fun Jacket(book: Audiobook) {
    val (drawing, side) = jackets[Math.floorMod(book.title.hashCode(), jackets.size)]
    Image(painterResource(drawing), contentDescription = null, Modifier.fillMaxSize(), BiasAlignment(side, 0f), ContentScale.Crop)
}

/** Each with the side that has to stay in sight when the picture is narrow. */
private val jackets = listOf(R.drawable.jacket_road to 0.3f, R.drawable.jacket_tram to -0.2f, R.drawable.jacket_garden to 0f)

private val covers = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

/** Reads no more pixels than about what [pixels] needs. */
private fun loadCover(path: String, pixels: Int): Bitmap? {
    if (!File(path).exists()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= pixels) sample *= 2
    return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.also { covers.put("$path|$pixels", it) }
}
