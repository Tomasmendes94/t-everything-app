package io.github.tomasmendes94.everything.feature.birthdays.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Contact photo, or coloured initials when there is none. */
@Composable
fun ContactAvatar(photoUri: String?, name: String, size: Dp = 40.dp) {
    val context = LocalContext.current
    val photo by produceState(PhotoCache.get(photoUri), photoUri) {
        if (photoUri != null && value == null) value = withContext(Dispatchers.IO) { PhotoCache.load(context, photoUri) }
    }
    val current = photo
    if (current != null) {
        Image(current, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(CircleShape))
    } else {
        val colors = MaterialTheme.colorScheme
        val (bg, fg) = when (abs(name.hashCode()) % 3) {
            0 -> colors.primaryContainer to colors.onPrimaryContainer
            1 -> colors.secondaryContainer to colors.onSecondaryContainer
            else -> colors.tertiaryContainer to colors.onTertiaryContainer
        }
        Box(Modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
            Text(initials(name), color = fg, style = MaterialTheme.typography.titleMedium)
        }
    }
}

private fun initials(name: String): String =
    name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }

private object PhotoCache {
    private val cache = LruCache<String, ImageBitmap>(200)

    fun get(uri: String?): ImageBitmap? = uri?.let { cache.get(it) }

    fun load(context: Context, uri: String): ImageBitmap? = runCatching {
        context.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
    }.getOrNull()?.also { cache.put(uri, it) }
}
