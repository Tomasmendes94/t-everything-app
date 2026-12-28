package io.github.tomasmendes94.everything.feature.passwords.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.withTranslation
import io.github.tomasmendes94.everything.core.vault.RecoveryCode
import java.io.FileOutputStream
import java.io.IOException

/** Opens Android's print dialog, from an activity. T itself writes the sheet nowhere. */
internal fun Context.printSheet(code: RecoveryCode) {
    getSystemService(PrintManager::class.java).print("T recovery sheet", RecoverySheet(this, code.text, date(System.currentTimeMillis())), null)
}

private class RecoverySheet(private val context: Context, private val code: String, private val today: String) : PrintDocumentAdapter() {
    private var paper: PrintAttributes? = null

    override fun onLayout(old: PrintAttributes?, new: PrintAttributes, stop: CancellationSignal, done: LayoutResultCallback, extras: Bundle?) {
        paper = new
        val info = PrintDocumentInfo.Builder("T recovery sheet.pdf").setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(1).build()
        done.onLayoutFinished(info, old != new)
    }

    override fun onWrite(pages: Array<out PageRange>, to: ParcelFileDescriptor, stop: CancellationSignal, done: WriteResultCallback) {
        val document = PrintedPdfDocument(context, checkNotNull(paper))
        try {
            val page = document.startPage(0)
            draw(page.canvas, RectF(page.info.contentRect))
            document.finishPage(page)
            document.writeTo(FileOutputStream(to.fileDescriptor))
            done.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (_: IOException) {
            done.onWriteFailed("The sheet could not be written")
        } finally {
            document.close()
        }
    }

    /** In points, 72 to an inch. */
    private fun draw(canvas: Canvas, paper: RectF) {
        val left = paper.left + 24
        val width = (paper.width() - 48).toInt()
        var y = paper.top + 24

        fun write(text: String, size: Float, face: Typeface = Typeface.DEFAULT, after: Float = 10f) {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size
                typeface = face
                color = Color.BLACK
            }
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width).setLineSpacing(2f, 1f).build()
            canvas.withTranslation(left, y) { layout.draw(this) }
            y += layout.height + after
        }

        fun lines(count: Int) {
            val paint = Paint().apply { color = Color.GRAY; strokeWidth = 0.7f }
            repeat(count) {
                y += 24
                canvas.drawLine(left, y, left + width, y, paint)
            }
            y += 20
        }

        write("Recovery sheet for T’s passwords", 20f, Typeface.DEFAULT_BOLD, after = 4f)
        write("Made on $today. An older sheet does not work any more.", 11f, after = 18f)
        write("Recovery code", 13f, Typeface.DEFAULT_BOLD, after = 6f)
        write(code.split("-").chunked(3).joinToString("\n") { it.joinToString("  -  ") }, 20f, Typeface.MONOSPACE, after = 18f)
        write("How to use it", 13f, Typeface.DEFAULT_BOLD, after = 6f)
        write(
            "1. Install T on a device and sign in with your Google account.\n" +
                "2. Open Passwords and tap “Use the recovery code”.\n" +
                "3. Type the code above. Capitals, spaces and dashes do not matter.\n" +
                "4. Choose a new master password.",
            12f, after = 18f,
        )
        write("Google password", 13f, Typeface.DEFAULT_BOLD, after = 2f)
        write("Write it here by hand. T never asks for it.", 10f, after = 0f)
        lines(1)
        write("Google’s backup codes", 13f, Typeface.DEFAULT_BOLD, after = 2f)
        write("From myaccount.google.com, under Security, 2-Step Verification. Write them here by hand. T never asks for them.", 10f, after = 0f)
        lines(5)
        write("Whoever has this sheet can open your vault. Keep it in two safe places, not as a photo or a file.", 11f)
    }
}
