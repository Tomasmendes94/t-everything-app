package io.github.tomasmendes94.everything.feature.audiobooks.library

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.core.graphics.scale
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.security.MessageDigest

/** Reads what is inside the files themselves. */
internal class FileReader(private val resolver: ContentResolver, private val coverDir: File) {
    /** Null for a file that is broken or is no audio after all. */
    fun info(file: Entry): FileInfo? = try {
        resolver.openFileDescriptor(Uri.parse(file.uri), "r")?.use { opened ->
            MediaMetadataRetriever().use { media ->
                media.setDataSource(opened.fileDescriptor)
                fun tag(key: Int) = media.extractMetadata(key)?.trim()?.ifEmpty { null }
                tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it > 0 }?.let { duration ->
                    FileInfo(
                        duration, tag(MediaMetadataRetriever.METADATA_KEY_TITLE), tag(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                        tag(MediaMetadataRetriever.METADATA_KEY_ARTIST), tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                        tag(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER), tag(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER),
                        // The stream is not closed: the file belongs to the lines around this.
                        readChapters(FileInputStream(opened.fileDescriptor).channel), hasPicture(media),
                    )
                }
            }
        }
    } catch (e: Exception) { // the media code throws all sorts of things for a broken file
        Log.w(TAG, "Cannot read an audio file", e)
        null
    }

    private fun hasPicture(media: MediaMetadataRetriever) = try {
        media.embeddedPicture != null
    } catch (_: OutOfMemoryError) { // a picture of 100 MB is no reason to lose the book
        false
    }

    /**
     * The path of the cover of a book, made when it is not there yet: the one in the audio, else an image next to it.
     * It is named after the file it comes from, so that a new cover is also a new file.
     */
    fun cover(audio: List<Entry>, images: List<Entry>): String? {
        for (source in audio.take(1) + images.take(2)) {
            val target = File(coverDir, name(source))
            if (target.exists()) return target.path
            try {
                val bytes = if (source.audio) picture(source) else resolver.openInputStream(Uri.parse(source.uri))?.use { it.readBytes() }
                if (bytes != null && write(bytes, target)) return target.path
            } catch (e: Exception) { // as above; the next image may do
                Log.w(TAG, "Cannot read a cover", e)
            } catch (e: OutOfMemoryError) {
                Log.w(TAG, "Cover too large", e)
            }
        }
        return null
    }

    /** Covers of books that are gone; they can be made again. */
    fun keepOnly(covers: Set<String>) = coverDir.listFiles().orEmpty().filter { it.path !in covers }.forEach { it.delete() }

    private fun picture(file: Entry) = resolver.openFileDescriptor(Uri.parse(file.uri), "r")?.use { opened ->
        MediaMetadataRetriever().use { media ->
            media.setDataSource(opened.fileDescriptor)
            media.embeddedPicture
        }
    }

    private fun name(file: Entry): String {
        val hash = MessageDigest.getInstance("SHA-256").digest("${file.name}/${file.size}/${file.modified}".toByteArray())
        return hash.take(12).joinToString("") { "%02x".format(it) } + ".jpg"
    }

    private fun write(picture: ByteArray, target: File): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(picture, 0, picture.size, bounds)
        val largest = maxOf(bounds.outWidth, bounds.outHeight)
        if (largest <= 0) return false
        val options = BitmapFactory.Options().apply { inSampleSize = Integer.highestOneBit((largest / COVER_SIZE).coerceAtLeast(1)) }
        val read = BitmapFactory.decodeByteArray(picture, 0, picture.size, options) ?: return false
        val factor = COVER_SIZE.toFloat() / maxOf(read.width, read.height)
        val small = if (factor >= 1) read else read.scale((read.width * factor).toInt().coerceAtLeast(1), (read.height * factor).toInt().coerceAtLeast(1))
        coverDir.mkdirs()
        val half = File(target.path + ".new")
        half.outputStream().use { if (!small.compress(Bitmap.CompressFormat.JPEG, 85, it)) throw IOException("No JPEG") }
        return half.renameTo(target)
    }
}

private const val COVER_SIZE = 1024
