package app.passkeychest.transfer

import app.passkeychest.backup.BackupPasskey
import app.passkeychest.crypto.PasskeyAlgorithm
import app.passkeychest.crypto.PasskeyKeys
import app.passkeychest.vault.PasskeyEntry
import app.passkeychest.webauthn.WebAuthn
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters
import org.bouncycastle.crypto.params.MLDSAPublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.bouncycastle.crypto.signers.MLDSASigner
import org.bouncycastle.crypto.util.PrivateKeyFactory
import org.bouncycastle.crypto.util.PrivateKeyInfoFactory
import org.bouncycastle.crypto.util.PublicKeyFactory
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

class CxfTest {
    private fun b64(b: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    private val now = 1_800_000_000_000L
    private val p256 = PasskeyKeys.generate(PasskeyAlgorithm.ES256)

    private fun passkey(
        key: ByteArray = p256.privateKey, id: String = b64(byteArrayOf(1, 2, 3)), rpId: String = "a.example",
        user: String = b64(byteArrayOf(9)), extra: String = "",
    ) = """{"type":"passkey","credentialId":"$id","rpId":"$rpId","username":"alice","userDisplayName":"Alice","userHandle":"$user","key":"${b64(key)}"$extra}"""

    private fun item(vararg credentials: String) = """{"id":"AA","creationAt":1700000000,"title":"t","credentials":[${credentials.joinToString(",")}]}"""
    private fun transfer(vararg items: String) = """{"version":{"major":1,"minor":0},"accounts":[{"id":"AA","items":[${items.joinToString(",")}]}]}"""
    private fun read(json: String) = CxfReader.read(json.toByteArray(), now)

    // ---- Reading ----

    @Test fun readsAPasskey() {
        val p = read(transfer(item(passkey()))).passkeys.single()
        assertArrayEquals(byteArrayOf(1, 2, 3), p.credentialId)
        assertArrayEquals(byteArrayOf(9), p.userId)
        assertArrayEquals(p256.privateKey, p.privateKey)
        assertEquals(listOf("a.example", "alice", "Alice"), listOf(p.rpId, p.userName, p.userDisplayName))
        assertEquals(PasskeyAlgorithm.ES256, p.alg)
        assertEquals(1_700_000_000_000L, p.createdAt)
        assertTrue(p.backupEligible)
        assertEquals(32, p.prfKey.size)
    }

    @Test fun keepsOnlyPasskeysAndCountsTheRest() {
        val password = """{"type":"basic-auth","username":{"value":"u"},"password":{"fieldType":"concealed-string","value":"s\"e}c]r{et\\"}}"""
        val note = """{"type":"note","content":{"value":"passkey"}}"""
        // Something that only looks like a passkey, inside another entry.
        val decoy = """{"type":"custom-fields","fields":[${passkey()}]}"""
        val r = read(transfer(item(password), item(note, passkey(), decoy), item()))
        assertEquals(1, r.passkeys.size)
        assertEquals(3, r.others)
        assertEquals(0, r.unusable)
    }

    @Test fun fieldOrderEscapesAndUnknownFieldsDoNotMatter() {
        val p = """{"new":[1,{"a":null}],"key":"${b64(p256.privateKey)}","userHandle":"CQ","username":"al\u00e8\ud83d\udd11\n","rpId":"a.example","credentialId":"AQID","type":"pass\u006bey"}"""
        val r = read("""{"x":-1.5e3,"accounts" : [ {"items":[{"credentials":[$p],"creationAt":1700000000,"y":true}]} ],"z":{}}""")
        assertEquals("alè\uD83D\uDD11\n", r.passkeys.single().userName)
        assertEquals(1_700_000_000_000L, r.passkeys.single().createdAt)
    }

    @Test fun oneBadPasskeyDoesNotStopTheOthers() {
        val bad = listOf(
            passkey(id = ""), passkey(id = b64(ByteArray(1024))), passkey(id = "***"),
            passkey(user = ""), passkey(user = b64(ByteArray(65))),
            passkey(rpId = "https://a.example"), passkey(rpId = "a.example/x"), passkey(rpId = "1.2.3.4"), passkey(rpId = ""),
            passkey(key = ByteArray(0)), passkey(key = ByteArray(40) { 7 }), passkey(key = p256.privateKey.copyOf(50)),
            """{"type":"passkey"}""", """{"type":"passkey","credentialId":5,"rpId":null,"userHandle":{},"key":[]}""",
        )
        val r = read(transfer(item(*bad.toTypedArray()), item(passkey())))
        assertEquals(1, r.passkeys.size)
        assertEquals(bad.size, r.unusable)
    }

    @Test fun refusesWhatIsNotATransfer() {
        val whole = transfer(item(passkey()))
        for (cut in listOf(0, 1, 20, whole.length / 2, whole.length - 1)) assertThrows("cut at $cut", JsonScanException::class.java) { read(whole.take(cut)) }
        for (bad in listOf("[]", "{}", "null", "{\"accounts\":[}", "{\"accounts\" []}", "{accounts:[]}")) assertThrows(bad, JsonScanException::class.java) { read(bad) }
        assertEquals(0, read("""{"accounts":[]}""").passkeys.size)
        assertEquals(0, read("""{"accounts":[null,{"items":7},{"items":[1,{"credentials":"x"}]}]}""").passkeys.size)
    }

    @Test(timeout = 5000) fun deepNestingIsRefusedInsteadOfCrashing() {
        val deep = "[".repeat(1_000_000)
        assertThrows(JsonScanException::class.java) { read("""{"x":$deep""") }
        assertThrows(JsonScanException::class.java) { read(transfer("""{"credentials":[{"a":${"{\"a\":".repeat(100_000)}""")) }
    }

    @Test fun longNamesAreCutAndImpossibleDatesReplaced() {
        val long = passkey().replace("\"alice\"", "\"${"x".repeat(1000)}\"")
        assertEquals(256, read(transfer(item(long))).passkeys.single().userName.length)
        for (date in listOf("0", "-5", "99999999999", "null", "\"1\"", "1e99")) {
            assertEquals(date, now, read(transfer(item(passkey())).replace("1700000000", date)).passkeys.single().createdAt)
        }
    }

    @Test fun takesThePrfKeyOnlyInTheFormItKnows() {
        val key = ByteArray(32) { it.toByte() }
        fun ext(alg: String, k: ByteArray, name: String = "hmacCredentials") = ""","fido2Extensions":{"credBlob":"AA","$name":{"algorithm":"$alg","credWithUV":"${b64(k)}","credWithoutUV":"AA"}}"""
        read(transfer(item(passkey(extra = ext("hmac-sha256", key))))).let { assertEquals(0, it.withoutPrf); assertArrayEquals(key, it.passkeys.single().prfKey) }
        for (e in listOf("", ext("hmac-sha512", key), ext("hmac-sha256", key.copyOf(16)), ext("hmac-sha256", key, "other"), ""","fido2Extensions":null""", ""","fido2Extensions":{"hmacCredentials":1}""")) {
            val r = read(transfer(item(passkey(extra = e))))
            assertEquals(1, r.withoutPrf)
            assertFalse(key.contentEquals(r.passkeys.single().prfKey))
            assertFalse("a new key must be random", r.passkeys.single().prfKey.all { it == 0.toByte() })
        }
    }

    // ---- Key formats ----

    @Test fun keysOfOtherKindsAreLeftOut() {
        fun ec(curve: String) = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec(curve)) }.generateKeyPair().private.encoded
        assertNull("P-521", TransferKeys.fromPkcs8(ec("secp521r1")))
        assertNull("RSA-2048", TransferKeys.fromPkcs8(KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().private.encoded))
        assertNull("X25519", TransferKeys.fromPkcs8(KeyPairGenerator.getInstance("X25519").generateKeyPair().private.encoded))
        // Same key size as P-256, named as another curve (secp256k1).
        val named = p256.privateKey.copyOf()
        val oid = byteArrayOf(0x2A, 0x86.toByte(), 0x48, 0xCE.toByte(), 0x3D, 3, 1, 7)
        val at = (0..named.size - oid.size).first { i -> oid.indices.all { named[i + it] == oid[it] } }
        named[at + 7] = 1
        assertNull("another curve", TransferKeys.fromPkcs8(named))
    }

    @Test fun mlDsaAndEd25519KeysMatchAnIndependentEncoder() {
        for (alg in PasskeyAlgorithm.entries.filter { it.postQuantum }) {
            val seed = PasskeyKeys.generate(alg).privateKey
            val full = MLDSAPrivateKeyParameters(alg.mldsa!!, seed.copyOf())
            val read = PrivateKeyFactory.createKey(TransferKeys.toPkcs8(alg, seed)) as MLDSAPrivateKeyParameters
            assertArrayEquals(alg.label, full.encoded, read.encoded)
            assertEquals(alg.mldsa, read.parameters)
            // Seed and expanded key together, as other software may write it.
            val both = PrivateKeyInfoFactory.createPrivateKeyInfo(full).encoded
            TransferKeys.fromPkcs8(both).let { assertNotNull(alg.label, it); assertArrayEquals(seed, it!!.privateKey); assertEquals(alg, it.alg) }
        }
        val ed = PasskeyKeys.generate(PasskeyAlgorithm.EDDSA).privateKey
        assertArrayEquals(ed, (PrivateKeyFactory.createKey(TransferKeys.toPkcs8(PasskeyAlgorithm.EDDSA, ed)) as Ed25519PrivateKeyParameters).encoded)
        assertArrayEquals(ed, TransferKeys.fromPkcs8(PrivateKeyInfoFactory.createPrivateKeyInfo(Ed25519PrivateKeyParameters(ed)).encoded)!!.privateKey)
    }

    // ---- Writing, and reading it again ----

    private fun verifies(alg: PasskeyAlgorithm, spki: ByteArray, data: ByteArray, sig: ByteArray): Boolean = when (alg) {
        PasskeyAlgorithm.ES256, PasskeyAlgorithm.ES384, PasskeyAlgorithm.RS256 -> {
            val (kind, name) = when (alg) {
                PasskeyAlgorithm.ES256 -> "EC" to "SHA256withECDSA"
                PasskeyAlgorithm.ES384 -> "EC" to "SHA384withECDSA"
                else -> "RSA" to "SHA256withRSA"
            }
            Signature.getInstance(name).run { initVerify(KeyFactory.getInstance(kind).generatePublic(X509EncodedKeySpec(spki))); update(data); verify(sig) }
        }
        PasskeyAlgorithm.EDDSA, PasskeyAlgorithm.ED25519 ->
            Ed25519Signer().run { init(false, PublicKeyFactory.createKey(spki) as Ed25519PublicKeyParameters); update(data, 0, data.size); verifySignature(sig) }
        else -> MLDSASigner().run { init(false, PublicKeyFactory.createKey(spki) as MLDSAPublicKeyParameters); update(data, 0, data.size); verifySignature(sig) }
    }

    @Test fun aPasskeyStillSignsAndGivesTheSamePrfAfterATransfer() {
        for (alg in PasskeyAlgorithm.entries) {
            val key = PasskeyKeys.generate(alg)
            val prf = ByteArray(32) { (it * 7 + alg.ordinal).toByte() }
            val sent = BackupPasskey(ByteArray(16) { it.toByte() }, "a.example", "A", byteArrayOf(9), "ali\"ce\\\u0001", "Alìce \uD83D\uDD11", alg, 1_700_000_000_000L, key.privateKey, prf)
            val r = CxfReader.read(CxfWriter.write(listOf(sent, sent), now), now)
            assertEquals(alg.label, 2, r.passkeys.size)
            assertEquals(0, r.withoutPrf + r.unusable + r.others)
            val got = r.passkeys[1]
            assertArrayEquals(sent.credentialId, got.credentialId)
            assertArrayEquals(sent.userId, got.userId)
            assertEquals(sent.userName, got.userName)
            assertEquals(sent.userDisplayName, got.userDisplayName)
            assertEquals(sent.createdAt, got.createdAt)
            // Both identifiers of Ed25519 come back as the common one.
            assertEquals(if (alg == PasskeyAlgorithm.ED25519) PasskeyAlgorithm.EDDSA else alg, got.alg)
            val data = "signed".toByteArray()
            assertTrue(alg.label, verifies(alg, key.spki, data, PasskeyKeys.sign(got.alg, got.privateKey, data)))
            val input = "input".toByteArray()
            assertArrayEquals(WebAuthn.prf(prf, input), WebAuthn.prf(got.prfKey, input))
        }
    }

    @Test fun writesWhatTheFormatRequires() {
        val p = BackupPasskey(byteArrayOf(1), "a.example", null, byteArrayOf(9), "alice", null, PasskeyAlgorithm.ES256, 1_700_000_000_000L, p256.privateKey, ByteArray(32) { 5 })
        fun credential(now: Long) = JSONObject(String(CxfWriter.write(listOf(p), now))).getJSONArray("accounts").getJSONObject(0).getJSONArray("items").getJSONObject(0)
        val item = credential(now)
        val c = item.getJSONArray("credentials").getJSONObject(0)
        assertEquals("alice", c.getString("userDisplayName"))
        val hmac = c.getJSONObject("fido2Extensions").getJSONObject("hmacCredentials")
        assertEquals("hmac-sha256", hmac.getString("algorithm"))
        assertEquals(b64(p.prfKey), hmac.getString("credWithUV"))
        assertEquals(32, Base64.getUrlDecoder().decode(hmac.getString("credWithoutUV")).size)
        assertFalse(hmac.getString("credWithoutUV") == hmac.getString("credWithUV"))
        // Stable from one export to the next.
        assertEquals(item.toString(), credential(now + 5_000_000).toString())
        JSONObject(String(CxfWriter.write(emptyList(), now)))
    }

    @Test fun theBufferKeepsToItsLimit() {
        val data = ByteArray(100_000) { it.toByte() }
        WipeableBuffer(16).use { assertTrue(it.readFrom(ByteArrayInputStream(data), data.size)); assertArrayEquals(data, it.toByteArray()) }
        WipeableBuffer(16).use { assertFalse(it.readFrom(ByteArrayInputStream(data), data.size - 1)) }
    }

    // ---- What an export offers ----

    private fun entry(alg: PasskeyAlgorithm = PasskeyAlgorithm.ES256, eligible: Boolean = true, hardware: Boolean = false, prf: Boolean = false, rejected: Long? = null, kept: Boolean = false) =
        ExportChoice(PasskeyEntry(byteArrayOf(1), "a.example", null, byteArrayOf(9), "alice", null, alg, 1L, null, ByteArray(0),
            backupEligible = eligible, hardware = hardware, prfUsed = prf, rejectedAt = rejected, keptByUser = kept))

    @Test fun whichPasskeysAnExportTicks() {
        assertTrue(entry().run { tickedAtFirst && notes.isEmpty() })
        for (alg in PasskeyAlgorithm.entries - PasskeyAlgorithm.ES256) assertTrue(entry(alg).run { tickedAtFirst && notes == listOf(ExportChoice.Note.UncommonAlgorithm) })
        assertTrue(entry(prf = true).run { tickedAtFirst && notes == listOf(ExportChoice.Note.UsedForEncryption) })
        assertFalse(entry(rejected = 5L).tickedAtFirst)
        assertTrue("offered again by the user", entry(rejected = 5L, kept = true).tickedAtFirst)
        assertFalse(entry(eligible = false).tickedAtFirst)
        assertTrue(entry(eligible = false).possible)
        assertFalse(entry(hardware = true, eligible = false).run { possible || tickedAtFirst })
    }
}
