package app.passkeychest

import app.passkeychest.backup.BackupCodec
import app.passkeychest.backup.BackupPasskey
import app.passkeychest.backup.normalizePassphrase
import app.passkeychest.crypto.AlgorithmOption
import app.passkeychest.crypto.AlgorithmPriority
import app.passkeychest.crypto.AlgorithmTier
import app.passkeychest.crypto.PasskeyAlgorithm
import app.passkeychest.crypto.PasskeyKeys
import app.passkeychest.util.B64
import app.passkeychest.webauthn.WebAuthn
import com.upokecenter.cbor.CBORObject
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.params.MLDSAPublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.bouncycastle.crypto.signers.MLDSASigner
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import javax.crypto.AEADBadTagException
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

private typealias O = AlgorithmOption

class WebAuthnTest {

    private val createJson = """
        {"rp":{"id":"webauthn.io","name":"webauthn.io"},
         "user":{"id":"dXNlcjE","name":"alice","displayName":"Alice"},
         "challenge":"Y2hhbGxlbmdl",
         "pubKeyCredParams":[{"type":"public-key","alg":-257},{"type":"public-key","alg":-49},{"type":"public-key","alg":-7}],
         "excludeCredentials":[{"type":"public-key","id":"AAEC"}],
         "extensions":{"credProps":true,"prf":{"eval":{"first":"AQID"}}}}
    """.trimIndent()

    @Test fun choosesByUserPriority() {
        val classicFirst = listOf(AlgorithmOption.ES256, AlgorithmOption.ES384, AlgorithmOption.ED25519, AlgorithmOption.ML_DSA_44, AlgorithmOption.ML_DSA_65, AlgorithmOption.ML_DSA_87)
        assertEquals(PasskeyAlgorithm.ES256, WebAuthn.chooseAlgorithm(listOf(-50, -7, -8), classicFirst))
        assertEquals(PasskeyAlgorithm.ML_DSA_44, WebAuthn.chooseAlgorithm(listOf(-50, -48), classicFirst))
        // Ed25519's two identifiers count as one option: the relying party's order decides.
        val edFirst = listOf(AlgorithmOption.ED25519, AlgorithmOption.ES384, AlgorithmOption.ES256, AlgorithmOption.ML_DSA_87, AlgorithmOption.ML_DSA_65, AlgorithmOption.ML_DSA_44)
        assertEquals(PasskeyAlgorithm.ED25519, WebAuthn.chooseAlgorithm(listOf(-7, -19, -8), edFirst))
        // A site that lists nothing means ES256 or RS256: the ranking chooses between them.
        val unlisted = WebAuthn.parseCreate(createJson.replace(Regex(""""pubKeyCredParams":\[.*?],"""), """"pubKeyCredParams":[],""")).algorithms
        assertEquals(listOf(-7, -257), unlisted)
        assertEquals(PasskeyAlgorithm.ES256, WebAuthn.chooseAlgorithm(unlisted, listOf(O.ED25519, O.ES256, O.RS256, O.ES384, O.ML_DSA_87, O.ML_DSA_65, O.ML_DSA_44)))
        assertEquals(PasskeyAlgorithm.RS256, WebAuthn.chooseAlgorithm(unlisted, listOf(O.ED25519, O.RS256, O.ES256, O.ES384, O.ML_DSA_87, O.ML_DSA_65, O.ML_DSA_44)))
        assertEquals(unlisted, WebAuthn.parseCreate(createJson.replace(Regex(""""pubKeyCredParams":\[.*?],"""), "")).algorithms)
        // A site that lists only credential types unknown here offers nothing usable: no passkey,
        // not the default meant for an empty list.
        val unknownType = WebAuthn.parseCreate(createJson.replace(Regex(""""pubKeyCredParams":\[.*?],"""),
            """"pubKeyCredParams":[{"type":"something-new","alg":-7}],""")).algorithms
        assertEquals(emptyList<Int>(), unknownType)
        assertEquals(null, WebAuthn.chooseAlgorithm(unknownType))
    }

    @Test fun readsStoredPriority() {
        assertEquals(listOf(O.ML_DSA_87, O.ML_DSA_65, O.ML_DSA_44, O.ES384, O.RS256, O.ES256, O.ED25519), O.DEFAULT)
        assertEquals(O.DEFAULT, AlgorithmPriority.parse(null))
        assertEquals(O.DEFAULT, AlgorithmPriority.parse("bogus"))
        // A saved order is kept as it is.
        val p256First = listOf(O.ES256, O.ML_DSA_87, O.ML_DSA_65, O.ML_DSA_44, O.RS256, O.ES384, O.ED25519)
        assertEquals(p256First, AlgorithmPriority.parse(p256First.joinToString(",") { it.key }))
        assertEquals(PasskeyAlgorithm.ES256, WebAuthn.chooseAlgorithm(listOf(-257, -7, -35), p256First))
        // Anything that isn't today's options, each once, gives the default: an algorithm
        // missing (an order saved before RSA-3072 existed) or one repeated.
        assertEquals(O.DEFAULT, AlgorithmPriority.parse("es256,ml-dsa-87,ml-dsa-65,ml-dsa-44,es384,ed25519"))
        assertEquals(O.DEFAULT, AlgorithmPriority.parse("es256,es256,ml-dsa-87,ml-dsa-65,ml-dsa-44,es384,ed25519"))
        // Every algorithm has a tier, in the default order.
        assertEquals(listOf(AlgorithmTier.PostQuantum, AlgorithmTier.Classical, AlgorithmTier.Legacy), O.DEFAULT.map { it.tier }.distinct())
    }

    @Test fun parsesCreateAndChoosesFirstSupportedAlgorithm() {
        val o = WebAuthn.parseCreate(createJson)
        assertEquals("webauthn.io", o.rpId)
        assertArrayEquals("user1".toByteArray(), o.userId)
        assertEquals(PasskeyAlgorithm.ML_DSA_65, WebAuthn.chooseAlgorithm(o.algorithms))
        assertEquals(null, WebAuthn.chooseAlgorithm(emptyList()))
        // ML-DSA wins even when listed last; then the classical tier (RSA-3072, P-384); then ES256
        // over Ed25519, which is only a fallback. The relying party's order never decides.
        assertEquals(PasskeyAlgorithm.ML_DSA_87, WebAuthn.chooseAlgorithm(listOf(-8, -7, -50, -48)))
        assertEquals(PasskeyAlgorithm.RS256, WebAuthn.chooseAlgorithm(listOf(-8, -7, -257)))
        assertEquals(PasskeyAlgorithm.ES384, WebAuthn.chooseAlgorithm(listOf(-7, -35, -257)))
        assertEquals(PasskeyAlgorithm.ES384, WebAuthn.chooseAlgorithm(listOf(-7, -35, -8)))
        assertEquals(PasskeyAlgorithm.ES256, WebAuthn.chooseAlgorithm(listOf(-8, -7)))
        assertEquals(PasskeyAlgorithm.ML_DSA_44, WebAuthn.chooseAlgorithm(listOf(-7, -35, -48)))
        assertEquals(PasskeyAlgorithm.EDDSA, WebAuthn.chooseAlgorithm(listOf(-8)))
        assertEquals(null, WebAuthn.chooseAlgorithm(listOf(-65535)))
        assertTrue(o.prfRequested && o.credPropsRequested)
        assertArrayEquals(byteArrayOf(0, 1, 2), o.excludeCredentials.single())
    }

    @Test fun rpIdOriginRules() {
        assertTrue(WebAuthn.rpIdMatchesWebOrigin("webauthn.io", "https://webauthn.io"))
        assertTrue(WebAuthn.rpIdMatchesWebOrigin("example.com", "https://login.example.com"))
        assertFalse(WebAuthn.rpIdMatchesWebOrigin("example.com", "https://badexample.com"))
        assertFalse(WebAuthn.rpIdMatchesWebOrigin("example.com", "http://example.com"))
        assertFalse(WebAuthn.rpIdMatchesWebOrigin("com", "https://example.com"))
        // A public suffix can't be the RP ID of the sites under it, including private suffixes.
        assertFalse(WebAuthn.rpIdMatchesWebOrigin("co.uk", "https://evil.co.uk"))
        assertFalse(WebAuthn.rpIdMatchesWebOrigin("github.io", "https://evil.github.io"))
        assertFalse(WebAuthn.rpIdMatchesWebOrigin("github.io", "https://a.b.github.io"))
        // Sites under a suffix are unaffected, and a suffix domain may still use its own name.
        assertTrue(WebAuthn.rpIdMatchesWebOrigin("bank.co.uk", "https://login.bank.co.uk"))
        assertTrue(WebAuthn.rpIdMatchesWebOrigin("alice.github.io", "https://alice.github.io"))
        assertTrue(WebAuthn.rpIdMatchesWebOrigin("github.io", "https://github.io"))
        assertTrue(WebAuthn.rpIdMatchesWebOrigin("localhost", "http://localhost:8080"))
    }

    @Test fun prfMatchesSpecDefinition() {
        val key = ByteArray(32) { it.toByte() }
        val input = "hello".toByteArray()
        val salt = MessageDigest.getInstance("SHA-256").digest("WebAuthn PRF".toByteArray() + byteArrayOf(0) + input)
        val expected = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(salt)
        assertArrayEquals(expected, WebAuthn.prf(key, input))
    }

    @Test fun es256RegistrationAndAssertionVerify() {
        val key = PasskeyKeys.generate(PasskeyAlgorithm.ES256)
        val credId = ByteArray(32) { 7 }
        val authData = WebAuthn.registrationAuthData("webauthn.io", credId, key.coseKey, backupEligible = true)
        // Flags: UP | UV | BE | AT. Never BS at registration: a new passkey is in no backup yet.
        assertEquals(0x4d, authData[32].toInt() and 0xff)
        assertArrayEquals(ByteArray(16), authData.copyOfRange(37, 53))
        assertEquals(0x45, WebAuthn.registrationAuthData("webauthn.io", credId, key.coseKey, false)[32].toInt() and 0xff)
        val att = CBORObject.DecodeFromBytes(WebAuthn.attestationObjectNone(authData))
        assertEquals("none", att["fmt"].AsString())
        assertArrayEquals(authData, att["authData"].GetByteString())
        val cose = CBORObject.DecodeFromBytes(authData.copyOfRange(37 + 16 + 2 + 32, authData.size))
        assertEquals(-7, cose[CBORObject.FromObject(3)].AsInt32())

        val assertion = WebAuthn.assertionAuthData("webauthn.io", backupEligible = true, backedUp = true)
        assertEquals(0x1d, assertion[32].toInt() and 0xff)
        // BS only once the passkey is in a backup file.
        assertEquals(0x0d, WebAuthn.assertionAuthData("webauthn.io", true, backedUp = false)[32].toInt() and 0xff)
        assertEquals(0x05, WebAuthn.assertionAuthData("webauthn.io", false, backedUp = false)[32].toInt() and 0xff)
        val cdh = WebAuthn.sha256("cd".toByteArray())
        val sig = PasskeyKeys.sign(PasskeyAlgorithm.ES256, key.privateKey, assertion + cdh)
        val pub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(key.spki))
        assertTrue(Signature.getInstance("SHA256withECDSA").run { initVerify(pub); update(assertion + cdh); verify(sig) })
    }

    @Test fun rs256RegistrationAndAssertionVerify() {
        val key = PasskeyKeys.generate(PasskeyAlgorithm.RS256)
        val cose = CBORObject.DecodeFromBytes(key.coseKey)
        assertEquals(3, cose[CBORObject.FromObject(1)].AsInt32())      // kty RSA
        assertEquals(-257, cose[CBORObject.FromObject(3)].AsInt32())   // alg RS256
        val n = cose[CBORObject.FromObject(-1)].GetByteString(); val e = cose[CBORObject.FromObject(-2)].GetByteString()
        assertEquals(3072 / 8, n.size)                                  // 3072-bit modulus, no leading zero
        assertArrayEquals(byteArrayOf(1, 0, 1), e)                      // 65537
        val pub = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(key.spki)) as java.security.interfaces.RSAPublicKey
        assertEquals(java.math.BigInteger(1, n), pub.modulus)
        val msg = "authData||hash".toByteArray()
        val sig = PasskeyKeys.sign(PasskeyAlgorithm.RS256, key.privateKey, msg)
        assertEquals(3072 / 8, sig.size)
        assertTrue(Signature.getInstance("SHA256withRSA").run { initVerify(pub); update(msg); verify(sig) })
        assertTrue(PasskeyKeys.isWellFormedPrivateKey(PasskeyAlgorithm.RS256, key.privateKey))
        // A 2048-bit key isn't what this app makes, so a backup can't bring one in.
        val small = java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        assertFalse(PasskeyKeys.isWellFormedPrivateKey(PasskeyAlgorithm.RS256, small.private.encoded))
    }

    @Test fun mlDsaSignaturesVerifyAgainstCoseKey() {
        for (alg in listOf(PasskeyAlgorithm.ML_DSA_44, PasskeyAlgorithm.ML_DSA_65, PasskeyAlgorithm.ML_DSA_87)) {
            val key = PasskeyKeys.generate(alg)
            assertEquals(32, key.privateKey.size)
            val cose = CBORObject.DecodeFromBytes(key.coseKey)
            assertEquals(7, cose[CBORObject.FromObject(1)].AsInt32())
            assertEquals(alg.cose, cose[CBORObject.FromObject(3)].AsInt32())
            val pub = MLDSAPublicKeyParameters(alg.mldsa!!, cose[CBORObject.FromObject(-1)].GetByteString())
            val msg = "authData||hash".toByteArray()
            val sig = PasskeyKeys.sign(alg, key.privateKey, msg)
            assertTrue(MLDSASigner().run { init(false, pub); update(msg, 0, msg.size); verifySignature(sig) })
            // Signing is randomized: the same message signed again gives another signature, which also verifies.
            val again = PasskeyKeys.sign(alg, key.privateKey, msg)
            assertFalse(sig.contentEquals(again))
            assertTrue(MLDSASigner().run { init(false, pub); update(msg, 0, msg.size); verifySignature(again) })
            // The SPKI carries the same public key (generation destroys the private key object afterwards).
            assertArrayEquals(pub.encoded, org.bouncycastle.asn1.x509.SubjectPublicKeyInfo.getInstance(key.spki).publicKeyData.bytes)
        }
    }

    /** The vault wipes the encoded form of a secret once it is decoded; the decoded keys must not share it. */
    @Test fun decodedSecretSurvivesWipingItsEncoding() {
        val secret = app.passkeychest.vault.PasskeySecret(ByteArray(48) { (it + 1).toByte() }, ByteArray(32) { (it + 101).toByte() })
        val encoded = secret.encode()
        val decoded = app.passkeychest.vault.PasskeySecret.decode(encoded)
        encoded.fill(0)
        assertArrayEquals(secret.privateKey, decoded.privateKey)
        assertArrayEquals(secret.prfKey, decoded.prfKey)
        decoded.wipe()
        assertTrue(decoded.privateKey.all { it == 0.toByte() } && decoded.prfKey.all { it == 0.toByte() })
    }

    /**
     * Signing must leave the caller's private key bytes intact for every algorithm: a key that is
     * signed with before it is sealed would otherwise be stored zeroed. (BouncyCastle's ML-DSA key
     * object keeps the seed array it is given and clears it on destroy().)
     */
    @Test fun signingDoesNotModifyThePrivateKey() {
        for (alg in PasskeyAlgorithm.entries) {
            val key = PasskeyKeys.generate(alg)
            val before = key.privateKey.clone()
            val msg = "authData||hash".toByteArray()
            PasskeyKeys.sign(alg, key.privateKey, msg)
            assertArrayEquals("$alg changed its private key", before, key.privateKey)
            assertTrue("$alg private key is all zero", key.privateKey.any { it != 0.toByte() })
            PasskeyKeys.sign(alg, key.privateKey, msg) // and the key still signs afterwards
        }
    }

    @Test fun es384SignaturesVerifyAgainstCoseAndSpki() {
        val key = PasskeyKeys.generate(PasskeyAlgorithm.ES384)
        val cose = CBORObject.DecodeFromBytes(key.coseKey)
        assertEquals(2, cose[CBORObject.FromObject(1)].AsInt32()) // EC2
        assertEquals(-35, cose[CBORObject.FromObject(3)].AsInt32())
        assertEquals(2, cose[CBORObject.FromObject(-1)].AsInt32()) // P-384
        val x = cose[CBORObject.FromObject(-2)].GetByteString()
        val y = cose[CBORObject.FromObject(-3)].GetByteString()
        assertEquals(48, x.size)
        assertEquals(48, y.size)
        val pub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(key.spki)) as java.security.interfaces.ECPublicKey
        assertEquals(384, pub.params.curve.field.fieldSize)
        // The COSE coordinates are the same point as the SPKI.
        assertArrayEquals(x, org.bouncycastle.util.BigIntegers.asUnsignedByteArray(48, pub.w.affineX))
        assertArrayEquals(y, org.bouncycastle.util.BigIntegers.asUnsignedByteArray(48, pub.w.affineY))
        val msg = "authData||hash".toByteArray()
        val sig = PasskeyKeys.sign(PasskeyAlgorithm.ES384, key.privateKey, msg)
        assertTrue(Signature.getInstance("SHA384withECDSA").run { initVerify(pub); update(msg); verify(sig) })
        assertFalse(Signature.getInstance("SHA256withECDSA").run { initVerify(pub); update(msg); verify(sig) })
    }

    @Test fun ed25519SignaturesVerifyAgainstCoseKey() {
        for (alg in listOf(PasskeyAlgorithm.EDDSA, PasskeyAlgorithm.ED25519)) {
            val key = PasskeyKeys.generate(alg)
            val cose = CBORObject.DecodeFromBytes(key.coseKey)
            assertEquals(1, cose[CBORObject.FromObject(1)].AsInt32()) // OKP
            assertEquals(alg.cose, cose[CBORObject.FromObject(3)].AsInt32())
            assertEquals(6, cose[CBORObject.FromObject(-1)].AsInt32()) // Ed25519
            val pub = Ed25519PublicKeyParameters(cose[CBORObject.FromObject(-2)].GetByteString(), 0)
            val msg = "authData||hash".toByteArray()
            val sig = PasskeyKeys.sign(alg, key.privateKey, msg)
            assertEquals(64, sig.size)
            assertTrue(Ed25519Signer().run { init(false, pub); update(msg, 0, msg.size); verifySignature(sig) })
            // SPKI must be the standard Ed25519 encoding (OID 1.3.101.112).
            assertEquals("1.3.101.112", SubjectPublicKeyInfo.getInstance(key.spki).algorithm.algorithm.id)
        }
    }

    @Test fun assertionResponseCarriesPrfForCredential() {
        val get = WebAuthn.parseGet("""{"rpId":"webauthn.io","challenge":"Y2g","allowCredentials":[{"type":"public-key","id":"BwcH"}],
            "extensions":{"prf":{"eval":{"first":"AQ"},"evalByCredential":{"BwcH":{"first":"Ag","second":"Aw"}}}}}""")
        val prfKey = ByteArray(32) { 1 }
        val json = JSONObject(WebAuthn.assertionResponse(byteArrayOf(7, 7, 7), "{}".toByteArray(), ByteArray(37), ByteArray(8),
            byteArrayOf(9), WebAuthn.prfOutputs(prfKey, get.prfFor("BwcH")!!)))
        val results = json.getJSONObject("clientExtensionResults").getJSONObject("prf").getJSONObject("results")
        assertEquals(B64.encode(WebAuthn.prf(prfKey, byteArrayOf(2))), results.getString("first"))
        assertEquals(B64.encode(WebAuthn.prf(prfKey, byteArrayOf(3))), results.getString("second"))
        assertArrayEquals(byteArrayOf(1), get.prfFor("other")!!.first)
    }

    /** WebAuthn's rules for PRF inputs are enforced here too, before the user is asked anything. */
    @Test fun prfInputsAreValidated() {
        fun get(allow: String, byCredential: String) = WebAuthn.parseGet(
            """{"rpId":"webauthn.io","challenge":"Y2g","allowCredentials":[$allow],"extensions":{"prf":{"evalByCredential":{$byCredential}}}}""")
        val listed = """{"type":"public-key","id":"BwcH"}"""
        val inputs = """{"first":"Ag"}"""
        fun refused(block: () -> Unit) = assertTrue(runCatching(block).exceptionOrNull() is IllegalArgumentException)
        refused { get("", """"BwcH":$inputs""") }                       // no allow list
        refused { get(listed, """"CAgI":$inputs""") }                   // not in the allow list
        refused { get(listed, """"":$inputs""") }                       // empty id
        refused { get(listed, """"BwcH":$inputs,"BwcH=":$inputs""") }   // the same credential twice
        assertEquals(1, get(listed, """"BwcH":$inputs""").prfEvalByCredential.size)
        refused {
            WebAuthn.parseCreate("""{"rp":{"id":"example.com"},"user":{"id":"dQ","name":"u"},"challenge":"Y2g",
                "pubKeyCredParams":[{"type":"public-key","alg":-7}],"extensions":{"prf":{"evalByCredential":{"BwcH":$inputs}}}}""")
        }
        // A second input that is present but empty still gets an output; an absent one doesn't.
        val both = WebAuthn.parseGet("""{"rpId":"webauthn.io","challenge":"Y2g","extensions":{"prf":{"eval":{"first":"AQ","second":""}}}}""")
        assertEquals(0, both.prfEval!!.second!!.size)
        assertNotNull(WebAuthn.prfOutputs(ByteArray(32) { 1 }, both.prfEval!!).second)
        val one = WebAuthn.parseGet("""{"rpId":"webauthn.io","challenge":"Y2g","extensions":{"prf":{"eval":{"first":"AQ"}}}}""")
        assertNull(one.prfEval!!.second)
    }

    @Test fun backupRoundTripAndTamperDetection() {
        val p = BackupPasskey(byteArrayOf(1, 2), "webauthn.io", null, byteArrayOf(3), "alice", null,
            PasskeyAlgorithm.ML_DSA_44, 1L, ByteArray(32) { 5 }, ByteArray(32) { 6 })
        val pw = "alpha bravo charlie delta echo foxtrot golf hotel india juliet"
        val file = BackupCodec.encrypt(listOf(p), pw)
        val back = BackupCodec.decrypt(file, "  Alpha  bravo charlie delta echo foxtrot golf hotel india JULIET ").single()
        assertArrayEquals(p.privateKey, back.privateKey)
        assertEquals(PasskeyAlgorithm.ML_DSA_44, back.alg)
        assertEquals(pw, normalizePassphrase(pw.uppercase()))
        assertThrowsBadTag { BackupCodec.decrypt(file, "wrong $pw") }
        // Changing a header field (bound as AAD) must break decryption.
        val tampered = JSONObject(String(file)).apply { getJSONObject("kdf").put("iterations", 4) }.toString().toByteArray()
        assertThrowsBadTag { BackupCodec.decrypt(tampered, pw) }
    }

    /** Both bundled lists have 7776 distinct typeable words, so a passphrase is ~129 bits in either language. */
    @Test fun dicewareListsHave7776TypeableWords() {
        for (path in listOf("src/main/res/raw/diceware_wordlist.txt", "src/main/res/raw-it/diceware_wordlist.txt")) {
            val words = java.io.File(path).readLines().filter { it.isNotEmpty() }
            assertEquals(path, 7776, words.toSet().size)
            assertTrue(path, words.all { it.matches(Regex("[a-z-]+")) })
            val phrase = app.passkeychest.backup.Diceware(java.io.File(path).inputStream()).generate()
            assertEquals(phrase, normalizePassphrase(phrase))
        }
    }

    /** A backup can't bring in a key of the wrong size or form. */
    @Test fun backupRefusesMalformedKeys() {
        val pw = "alpha bravo charlie delta echo foxtrot golf hotel india juliet"
        fun passkey(alg: PasskeyAlgorithm, privateKey: ByteArray, prfKey: ByteArray = ByteArray(32) { 6 }) =
            BackupPasskey(byteArrayOf(1), "webauthn.io", null, byteArrayOf(3), "alice", null, alg, 1L, privateKey, prfKey)
        fun refused(p: BackupPasskey) = assertTrue(runCatching { BackupCodec.decrypt(BackupCodec.encrypt(listOf(p), pw), pw) }
            .exceptionOrNull() is app.passkeychest.backup.BackupFormatException)
        refused(passkey(PasskeyAlgorithm.ML_DSA_65, ByteArray(31)))
        refused(passkey(PasskeyAlgorithm.EDDSA, ByteArray(33)))
        refused(passkey(PasskeyAlgorithm.ES256, ByteArray(32)))                               // not PKCS#8
        refused(passkey(PasskeyAlgorithm.ES256, PasskeyKeys.generate(PasskeyAlgorithm.ES384).privateKey)) // wrong curve
        refused(passkey(PasskeyAlgorithm.ML_DSA_65, ByteArray(32), prfKey = ByteArray(16)))
        for (alg in PasskeyAlgorithm.entries) {
            val back = BackupCodec.decrypt(BackupCodec.encrypt(listOf(passkey(alg, PasskeyKeys.generate(alg).privateKey)), pw), pw)
            assertEquals(alg, back.single().alg)
        }
    }

    @Test fun backupKeepsWhetherAPasskeyWasUsedForEncryption() {
        fun passkey(prfUsed: Boolean) = BackupPasskey(byteArrayOf(if (prfUsed) 1 else 2), "webauthn.io", null, byteArrayOf(3), "alice", null,
            PasskeyAlgorithm.ML_DSA_44, 1L, ByteArray(32) { 5 }, ByteArray(32) { 6 }, prfUsed = prfUsed)
        val pw = "alpha bravo charlie delta echo foxtrot golf hotel india juliet"
        val back = BackupCodec.decrypt(BackupCodec.encrypt(listOf(passkey(true), passkey(false)), pw), pw)
        assertEquals(listOf(true, false), back.map { it.prfUsed })
    }

    @Test fun backupKeepsThatASiteRejectedAPasskey() {
        fun passkey(id: Byte, rejectedAt: Long?) = BackupPasskey(byteArrayOf(id), "webauthn.io", null, byteArrayOf(3), "alice", null,
            PasskeyAlgorithm.ML_DSA_44, 1L, ByteArray(32) { 5 }, ByteArray(32) { 6 }, rejectedAt = rejectedAt)
        val pw = "alpha bravo charlie delta echo foxtrot golf hotel india juliet"
        val back = BackupCodec.decrypt(BackupCodec.encrypt(listOf(passkey(1, 1_800_000_000_000), passkey(2, null)), pw), pw)
        assertEquals(listOf(1_800_000_000_000, null), back.map { it.rejectedAt })
    }

    private fun assertThrowsBadTag(block: () -> Unit) {
        try { block(); throw AssertionError("expected AEADBadTagException") } catch (_: AEADBadTagException) {}
    }
}
