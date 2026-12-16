package app.passkeychest.util

import java.util.Base64

/** Unpadded base64url, the encoding WebAuthn JSON uses. Decoding also accepts padding. */
object B64 {
    private val enc = Base64.getUrlEncoder().withoutPadding()
    private val dec = Base64.getUrlDecoder()
    fun encode(b: ByteArray): String = enc.encodeToString(b)
    fun decode(s: String): ByteArray = dec.decode(s.trimEnd('='))
}
