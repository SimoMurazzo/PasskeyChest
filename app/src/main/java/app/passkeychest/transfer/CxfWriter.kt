package app.passkeychest.transfer

import app.passkeychest.backup.BackupPasskey
import app.passkeychest.crypto.Aead
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Writes passkeys in the Credential Exchange Format 1.0, for another app to import. Built as bytes,
 * never as text, so that the keys in it can be wiped.
 */
internal object CxfWriter {
    /** One account with an item for each passkey. The caller wipes the result, and the keys of [passkeys]. */
    fun write(passkeys: List<BackupPasskey>, now: Long = System.currentTimeMillis()): ByteArray = WipeableBuffer().use { out ->
        // PasskeyChest has no accounts of its own, so this one has no name.
        out.raw("""{"version":{"major":1,"minor":0},"exporterRpId":"app.passkeychest","exporterDisplayName":"PasskeyChest","timestamp":${now / 1000},""")
        out.raw(""""accounts":[{"id":""").binary(Aead.randomBytes(16)).raw(""","username":"","email":"","collections":[],"items":[""")
        passkeys.forEachIndexed { i, p ->
            if (i > 0) out.raw(",")
            out.item(p)
        }
        out.raw("]}]}")
        out.toByteArray()
    }

    private fun WipeableBuffer.item(p: BackupPasskey) {
        // The same for every export of a passkey, so that an app can recognise it.
        raw("""{"id":""").binary(MessageDigest.getInstance("SHA-256").digest(p.credentialId))
        raw(""","creationAt":${p.createdAt / 1000},"modifiedAt":${p.createdAt / 1000},"title":""").text(p.label ?: p.rpName ?: p.rpId)
        raw(""","credentials":[{"type":"passkey","credentialId":""").binary(p.credentialId)
        raw(""","rpId":""").text(p.rpId)
        raw(""","username":""").text(p.userName)
        raw(""","userDisplayName":""").text(p.userDisplayName ?: p.userName)
        raw(""","userHandle":""").binary(p.userId)
        raw(""","key":""")
        TransferKeys.toPkcs8(p.alg, p.privateKey).let { key -> try { binary(key) } finally { key.fill(0) } }
        raw(""","fido2Extensions":{"hmacCredentials":{"algorithm":"hmac-sha256","credWithUV":""").binary(p.prfKey)
        raw(""","credWithoutUV":""")
        withoutUv(p.prfKey).let { key -> try { binary(key) } finally { key.fill(0) } }
        raw("}}}]}")
    }

    /**
     * The format also requires a PRF key for sign-ins without user verification. This app has none,
     * because it never does those, and has to make one up that is the same in every export.
     */
    private fun withoutUv(prfKey: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(prfKey, "HmacSHA256"))
        doFinal("PasskeyChest CXF credWithoutUV".toByteArray())
    }

    private fun WipeableBuffer.raw(s: String) = apply { append(s.toByteArray()) }

    private fun WipeableBuffer.binary(data: ByteArray) = apply {
        raw("\"")
        val encoded = Base64.getUrlEncoder().withoutPadding().encode(data)
        append(encoded)
        encoded.fill(0)
        raw("\"")
    }

    private fun WipeableBuffer.text(s: String) = raw(buildString {
        append('"')
        for (c in s) when {
            c == '"' || c == '\\' -> append('\\').append(c)
            c < ' ' || c.isSurrogate() -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
        append('"')
    })
}
