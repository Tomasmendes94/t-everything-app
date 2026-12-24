package io.github.tomasmendes94.everything.feature.audiobooks.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.audiobooks.library.Audiobook
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The cover, or a coloured tile with the title. For a screen reader it is nothing: the title is always next to it. */
@Composable
internal fun Cover(book: Audiobook, size: Dp, modifier: Modifier = Modifier) {
    val pixels = with(LocalDensity.current) { size.roundToPx() }
    val picture by produceState(book.cover?.let { covers.get("$it|$pixels") }, book.cover, pixels) {
        value = book.cover?.let { path -> withContext(Dispatchers.IO) { loadCover(path, pixels) } }
    }
    val tone = tones[Math.floorMod(book.title.hashCode(), tones.size)]
    Box(modifier.size(size).clip(RoundedCornerShape(size / 9)).background(tone.soft).clearAndSetSemantics {}, Alignment.Center) {
        val shown = picture
        if (shown != null) {
            Image(shown.asImageBitmap(), contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            val style = when {
                size < 80.dp -> MaterialTheme.typography.labelSmall
                size < 160.dp -> MaterialTheme.typography.titleSmall
                else -> MaterialTheme.typography.headlineMedium
            }
            Text(book.title, Modifier.padding(size / 12), color = tone.ink, style = style, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val tones = listOf(Tone.Amber, Tone.Teal, Tone.Violet, Tone.Orange, Tone.Indigo, Tone.Pink)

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
