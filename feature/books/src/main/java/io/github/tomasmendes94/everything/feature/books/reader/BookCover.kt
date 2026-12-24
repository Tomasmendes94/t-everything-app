package io.github.tomasmendes94.everything.feature.books.reader

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.books.R
import io.github.tomasmendes94.everything.feature.books.store.Book
import io.github.tomasmendes94.everything.feature.books.store.FileState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun BookCover(book: Book, modifier: Modifier) = key(book.cover) {
    val cover by produceState<ImageBitmap?>(null) {
        val path = book.cover ?: return@produceState
        value = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap()
        }
    }
    Box(
        modifier.aspectRatio(0.7f).clip(RoundedCornerShape(10.dp)).background(Tone.Violet.soft),
        contentAlignment = Alignment.Center,
    ) {
        val image = cover
        if (image != null) {
            Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        } else {
            Text(
                book.title, Modifier.padding(10.dp), style = MaterialTheme.typography.titleSmall,
                color = Tone.Violet.ink, maxLines = 5, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun BookProgress(book: Book) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val progress = book.progress
    if (progress != null) {
        LinearProgressIndicator(
            progress = { progress.toFloat() }, modifier = Modifier.fillMaxWidth(),
            color = Tone.Violet.strong, trackColor = Tone.Violet.soft,
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(progress?.let(::percent) ?: book.format.name, style = MaterialTheme.typography.labelMedium, color = Tone.Violet.ink)
        val state = when (val file = book.file) {
            FileState.Here -> null
            FileState.InCloud -> R.drawable.book_cloud to "In the cloud"
            is FileState.Uploading -> R.drawable.book_upload to transfer("Uploading", file.progress)
            is FileState.Downloading -> R.drawable.book_download to transfer("Downloading", file.progress)
        }
        state?.let { (icon, label) ->
            Icon(painterResource(icon), label, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun transfer(action: String, progress: Float?) = progress?.let { "$action ${percent(it.toDouble())}" } ?: action
