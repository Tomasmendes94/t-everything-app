package io.github.tomasmendes94.everything.feature.passwords.pc

import com.google.zxing.BarcodeFormat
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PcTest {
    private fun picture(size: Int, dark: (x: Int, y: Int) -> Boolean) =
        RGBLuminanceSource(size, size, IntArray(size * size) { if (dark(it % size, it / size)) 0 else 0xFFFFFF })

    @Test
    fun theCodeIsReadFromAPicture() {
        val text = "T1.${"a".repeat(43)}.${"B".repeat(87)}"
        val code = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 300, 300)
        assertEquals(text, readQr(picture(300, code::get)))
        // Held on its side.
        assertEquals(text, readQr(picture(300) { x, y -> code[y, 299 - x] }))
        assertNull(readQr(picture(300) { x, y -> y < 150 && code[x, y] }))
        assertNull(readQr(picture(300) { _, _ -> false }))
    }

    @Test
    fun onlyWhatTKnowsIsSaid() {
        assertNull(given(200).problem)
        assertEquals(Given.TOO_OLD, given(410))
        assertTrue(given(410).scanAgain)
        // It may have arrived.
        listOf(502, 504).forEach { assertEquals(Given.NO_ANSWER, given(it)) }
        listOf(400, 404, 413, 429, 500, 503).forEach { assertEquals(Given.FAILED, given(it)) }
    }
}
