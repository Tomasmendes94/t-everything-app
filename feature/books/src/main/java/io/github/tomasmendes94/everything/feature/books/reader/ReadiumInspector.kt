package io.github.tomasmendes94.everything.feature.books.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Size
import androidx.core.graphics.createBitmap
import io.github.tomasmendes94.everything.feature.books.store.BookDetails
import io.github.tomasmendes94.everything.feature.books.store.BookException
import io.github.tomasmendes94.everything.feature.books.store.BookFormat
import io.github.tomasmendes94.everything.feature.books.store.BookInspector
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.encryption.encryption
import org.readium.r2.shared.publication.services.coverFitting
import org.readium.r2.shared.publication.services.isRestricted
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.shared.util.use
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.epub.EpubParser

private const val COVER = 1024
private const val PROTECTED = "This book is copy-protected, so T can't open it."
internal const val BROKEN = "T can't read this book. Try another copy in EPUB or PDF."

class ReadiumInspector(context: Context) : BookInspector {
    private val http by lazy { DefaultHttpClient() }
    private val assets by lazy { AssetRetriever(context.contentResolver, http) }
    private val opener by lazy { PublicationOpener(EpubParser(http)) }

    override suspend fun inspect(file: File): BookDetails = withContext(Dispatchers.IO) {
        try {
            if (file.isPdf()) {
                openPdf(file).use { pdf ->
                    val cover = pdf.openPage(0).use { page ->
                        val scale = COVER.toDouble() / maxOf(page.width, page.height)
                        val bitmap = createBitmap(
                            (page.width * scale).roundToInt(), (page.height * scale).roundToInt(),
                        )
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap.jpeg()
                    }
                    BookDetails(BookFormat.PDF, file.nameWithoutExtension, null, cover)
                }
            } else {
                openEpub(file).use { book ->
                    val metadata = book.metadata
                    BookDetails(
                        BookFormat.EPUB,
                        metadata.title?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension,
                        metadata.authors.joinToString { it.name }.ifBlank { null },
                        book.coverFitting(Size(COVER, COVER))?.jpeg(),
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: BookException) {
            throw e
        } catch (e: Exception) {
            throw BookException(BROKEN, e)
        }
    }

    internal suspend fun openEpub(file: File): Publication {
        val asset = assets.retrieve(file).getOrElse { throw BookException(BROKEN) }
        val book = try {
            opener.open(asset, allowUserInteraction = false).getOrElse { throw BookException(BROKEN) }
        } catch (e: Exception) {
            asset.close()
            throw e
        }
        try {
            // Some EPUBs encrypt the chapters without naming a known protection scheme.
            // Obfuscated fonts, on the other hand, are fine.
            if (book.isRestricted || book.readingOrder.any { it.properties.encryption != null }) {
                throw BookException(PROTECTED)
            }
            if (book.readingOrder.isEmpty()) throw BookException(BROKEN)
            for (chapter in book.readingOrder) {
                val resource = book.get(chapter) ?: throw BookException(BROKEN)
                resource.close()
            }
            return book
        } catch (e: Exception) {
            book.close()
            throw e
        }
    }
}

// The picker can supply a file without an extension.
internal fun File.isPdf(): Boolean = inputStream().use {
    val header = ByteArray(1024)
    it.read(header)
    header.toString(Charsets.ISO_8859_1).contains("%PDF-")
}

internal fun openPdf(file: File): PdfRenderer {
    val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    return try {
        PdfRenderer(descriptor).also {
            if (it.pageCount == 0) {
                it.close()
                throw BookException(BROKEN)
            }
        }
    } catch (e: Exception) {
        descriptor.close()
        if (e is SecurityException) throw BookException(PROTECTED, e)
        throw BookException(BROKEN, e)
    }
}

private fun Bitmap.jpeg(): ByteArray? = ByteArrayOutputStream().use {
    if (compress(Bitmap.CompressFormat.JPEG, 88, it)) it.toByteArray() else null
}
