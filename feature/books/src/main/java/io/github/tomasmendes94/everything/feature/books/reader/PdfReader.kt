package io.github.tomasmendes94.everything.feature.books.reader

import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private data class Zoom(val scale: Float = 1f, val pan: Offset = Offset.Zero) {
    fun change(factor: Float, delta: Offset, viewport: Size, paper: Size, pivot: Offset = Offset.Zero): Zoom {
        val next = (scale * factor).coerceIn(1f, 6f)
        if (next == 1f) return Zoom()
        val limitX = ((paper.width * next - viewport.width) / 2).coerceAtLeast(0f)
        val limitY = ((paper.height * next - viewport.height) / 2).coerceAtLeast(0f)
        val moved = (pan - pivot) * (next / scale) + pivot + delta
        return Zoom(next, Offset(moved.x.coerceIn(-limitX, limitX), moved.y.coerceIn(-limitY, limitY)))
    }
}

private data class Render(val image: ImageBitmap, val paper: Size)

internal class PdfReader(private val renderer: PdfRenderer, initial: Int) {
    val count = renderer.pageCount
    private val pager = PagerState(currentPage = initial - 1) { count }
    private val lock = Mutex()
    private var closed = false

    suspend fun close() = lock.withLock {
        closed = true
        renderer.close()
    }

    suspend fun go(number: Int) = pager.scrollToPage(number - 1)

    // The renderer allows just one open page. Even at 6x, only rasterise the visible rectangle.
    private suspend fun render(index: Int, size: IntSize, zoom: Zoom): Render = withContext(Dispatchers.IO) {
        lock.withLock {
            if (closed) throw CancellationException()
            renderer.openPage(index).use { page ->
                val fit = minOf(size.width.toFloat() / page.width, size.height.toFloat() / page.height)
                val scale = fit * zoom.scale
                val matrix = Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(
                        (size.width - page.width * scale) / 2 + zoom.pan.x,
                        (size.height - page.height * scale) / 2 + zoom.pan.y,
                    )
                }
                val bitmap = createBitmap(size.width, size.height)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                Render(bitmap.asImageBitmap(), Size(page.width * fit, page.height * fit))
            }
        }
    }

    @Composable
    fun Pages(shown: (Page) -> Unit, toggleBars: () -> Unit, failed: () -> Unit) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { index ->
            var size by remember { mutableStateOf(IntSize.Zero) }
            val settled = pager.settledPage == index
            var zoom by remember(size, settled) { mutableStateOf(Zoom()) }
            var preview by remember(size) { mutableStateOf<Render?>(null) }
            var detail by remember(size, zoom) { mutableStateOf<Render?>(null) }

            LaunchedEffect(size) {
                if (size.width > 0 && size.height > 0) {
                    try {
                        preview = render(index, size, Zoom())
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        failed()
                    }
                }
            }
            LaunchedEffect(settled, preview) {
                if (settled && preview != null) shown(pdfPage(index + 1, count))
            }
            LaunchedEffect(zoom) {
                if (zoom.scale > 1f) {
                    delay(100)
                    try {
                        detail = render(index, size, zoom)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        failed()
                    }
                }
            }

            val transform = rememberTransformableState { factor, pan, _ ->
                preview?.let { zoom = zoom.change(factor, pan, size.toSize(), it.paper) }
            }
            Box(
                Modifier.fillMaxSize().clipToBounds().onSizeChanged { size = it }
                    .transformable(transform, canPan = { zoom.scale > 1f })
                    .pointerInput(size, settled) {
                        detectTapGestures(
                            onTap = { toggleBars() },
                            onDoubleTap = { tap ->
                                val paper = preview?.paper ?: return@detectTapGestures
                                val pivot = tap - Offset(size.width / 2f, size.height / 2f)
                                zoom = if (zoom.scale > 1f) Zoom()
                                else zoom.change(2.5f, Offset.Zero, size.toSize(), paper, pivot)
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                val visible = detail ?: preview
                if (visible == null) {
                    CircularProgressIndicator()
                } else {
                    Image(
                        visible.image, "Page ${index + 1} of $count",
                        Modifier.fillMaxSize().graphicsLayer {
                            if (detail == null) {
                                scaleX = zoom.scale
                                scaleY = zoom.scale
                                translationX = zoom.pan.x
                                translationY = zoom.pan.y
                            }
                        },
                    )
                }
            }
        }
    }
}
