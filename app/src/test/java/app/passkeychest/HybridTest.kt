package app.passkeychest

import app.passkeychest.hybrid.Hybrid
import app.passkeychest.hybrid.QrDecoder
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridTest {
    @Test fun acceptsOnlyFidoLinks() {
        assertTrue(Hybrid.isFidoLink("FIDO:/12345678901234567"))
        assertTrue(Hybrid.isFidoLink("fido:/0"))
        assertFalse(Hybrid.isFidoLink("FIDO:/"))
        assertFalse(Hybrid.isFidoLink("FIDO:/123a"))
        assertFalse(Hybrid.isFidoLink("FIDO:/123\n"))
        assertFalse(Hybrid.isFidoLink("https://example.com/FIDO:/123"))
        assertFalse(Hybrid.isFidoLink("intent://FIDO:/123"))
    }

    /** Renders a QR code into a camera-like brightness plane (with row padding) and reads it back. */
    @Test fun decodesQrFromALumaPlane() {
        val link = "FIDO:/" + "0123456789".repeat(14)
        val matrix = QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, 400, 400)
        val width = 640; val height = 480; val rowStride = 704 // stride wider than the image, as cameras do
        val luma = ByteArray(rowStride * height) { 0xC0.toByte() }
        for (y in 0 until 400) for (x in 0 until 400) {
            if (matrix[x, y]) luma[(y + 40) * rowStride + x + 120] = 0x10
        }
        assertEquals(link, QrDecoder.decode(luma, rowStride, width, height))
        assertNull(QrDecoder.decode(ByteArray(rowStride * height) { 0x80.toByte() }, rowStride, width, height))
    }
}
