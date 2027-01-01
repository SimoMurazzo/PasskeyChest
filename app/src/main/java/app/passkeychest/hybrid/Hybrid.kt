package app.passkeychest.hybrid

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/**
 * Using this phone's passkeys on a computer, to sign in or to create one ("hybrid", the QR-code flow). PasskeyChest does not run
 * that protocol itself: it only reads the QR code and hands it to Google Play Services, which
 * connects to the computer and then lets the user pick PasskeyChest to answer the request.
 */
object Hybrid {
    const val PLAY_SERVICES = "com.google.android.gms"
    private const val PREFIX = "FIDO:/"

    /** A hybrid QR code: `FIDO:/` followed by digits only (CTAP 2.2). Anything else is refused. */
    fun isFidoLink(text: String): Boolean =
        text.length > PREFIX.length && text.regionMatches(0, PREFIX, 0, PREFIX.length, ignoreCase = true) &&
            text.substring(PREFIX.length).all { it in '0'..'9' }

    /** Sent to Play Services only, so no other app can receive the code. */
    fun handOffIntent(link: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(link)).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(PLAY_SERVICES)

    /** Whether Play Services is installed at all. Updates from sites come only through it. */
    fun playServicesInstalled(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(PLAY_SERVICES, 0) }.isSuccess

    /** Whether Play Services is installed and accepts hybrid QR codes; without it the button is hidden. */
    fun available(context: Context): Boolean =
        context.packageManager.resolveActivity(handOffIntent("${PREFIX}0"), 0) != null
}

/** Finds a QR code in a camera frame's brightness (Y) plane. Returns its text, or null. */
object QrDecoder {
    private val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE), DecodeHintType.TRY_HARDER to true)

    fun decode(luma: ByteArray, rowStride: Int, width: Int, height: Int): String? = try {
        val source = PlanarYUVLuminanceSource(luma, rowStride, height, 0, 0, width, height, false)
        QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), hints).text
    } catch (_: ReaderException) {
        null
    }
}
