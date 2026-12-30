package io.github.tomasmendes94.everything.feature.books.reader

import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.Palette
import io.github.tomasmendes94.everything.core.ui.PictureShape
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.feature.books.R
import io.github.tomasmendes94.everything.feature.books.store.Book
import io.github.tomasmendes94.everything.feature.books.store.FileState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The cover, or a drawing for a book without one. The title is always next to it. */
@Composable
internal fun BookCover(book: Book, modifier: Modifier) = key(book.cover) {
    val cover by produceState(Shown(null, isRead = book.cover == null)) {
        val path = book.cover ?: return@produceState
        value = Shown(
            withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap() },
            isRead = true,
        )
    }
    Box(modifier.aspectRatio(2 / 3f).clip(PictureShape).background(Palette.Sky)) {
        val image = cover.image
        if (image != null) {
            Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        } else if (cover.isRead) {
            val (drawing, side) = jackets[Math.floorMod(book.title.hashCode(), jackets.size)]
            Image(painterResource(drawing), null, Modifier.fillMaxSize(), BiasAlignment(side, 0f), ContentScale.Crop)
        }
    }
}

private class Shown(val image: ImageBitmap?, val isRead: Boolean)

/** Each with the side that has to stay in sight. */
private val jackets = listOf(R.drawable.jacket_road to 0.2f, R.drawable.jacket_tram to -0.2f, R.drawable.jacket_garden to 0f)

/** "42% read" */
internal fun readText(book: Book) = book.progress?.let { "${percent(it)} read" } ?: "Not started"

/** Whether you can read the book without a connection. */
@Composable
internal fun Availability(book: Book) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    TIcon(where(book.file), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(whereText(book.file), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@DrawableRes
private fun where(file: FileState) = when (file) {
    FileState.Here -> TIcons.Phone
    FileState.InCloud -> TIcons.Cloud
    is FileState.Uploading -> TIcons.Upload
    is FileState.Downloading -> TIcons.Download
}

internal fun whereText(file: FileState) = when (file) {
    FileState.Here -> "On this device"
    FileState.InCloud -> "In the cloud"
    is FileState.Uploading -> transfer("Uploading", file.progress)
    is FileState.Downloading -> transfer("Downloading", file.progress)
}

private fun transfer(action: String, progress: Float?) = progress?.let { "$action ${percent(it.toDouble())}" } ?: action
