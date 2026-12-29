package app.passkeychest

import app.passkeychest.crypto.PasskeyAlgorithm
import app.passkeychest.crypto.PasskeyKeys
import app.passkeychest.crypto.StorageMode
import app.passkeychest.crypto.isKeysNotReleased
import app.passkeychest.crypto.StoragePlan
import app.passkeychest.util.B64
import app.passkeychest.webauthn.PrfOutputs
import app.passkeychest.webauthn.WebAuthn
import com.upokecenter.cbor.CBORObject
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Passkeys kept in the secure element: what is decided, flagged and answered for them. */
class SecureElementPasskeyTest {
    private val anyAndP256 = listOf(-50, -7)
    private val noP256 = listOf(-50, -8)

    @Test fun storedModeDefaultsToVault() {
        assertEquals(StorageMode.Vault, StorageMode.parse(null))
        assertEquals(StorageMode.Vault, StorageMode.parse("something else"))
        for (mode in StorageMode.entries) assertEquals(mode, StorageMode.parse(mode.key))
    }

    @Test fun planFollowsTheModeWhereTheSiteAcceptsP256() {
        assertEquals(StoragePlan.Vault, StoragePlan.of(StorageMode.Vault, anyAndP256))
        assertEquals(StoragePlan.SecureElement, StoragePlan.of(StorageMode.SecureElement, anyAndP256))
        assertEquals(StoragePlan.Ask, StoragePlan.of(StorageMode.Ask, anyAndP256))
        // A site that lists no algorithms reaches here as ES256 or RS256 (see WebAuthn.parseCreate).
        assertEquals(StoragePlan.SecureElement, StoragePlan.of(StorageMode.SecureElement, listOf(-7, -257)))
    }

    @Test fun withoutP256TheStrictModeRefusesAndTheOthersSayWhatHappens() {
        assertEquals(StoragePlan.Vault, StoragePlan.of(StorageMode.Vault, noP256))
        // "Only" means only: never the vault instead. "Ask" still asks, with the vault as the one choice.
        assertEquals(StoragePlan.Refuse, StoragePlan.of(StorageMode.SecureElement, noP256))
        assertEquals(StoragePlan.AskVaultOnly, StoragePlan.of(StorageMode.Ask, noP256))
    }

    @Test fun flagsSayNotBackedUp() {
        val be = 0x08; val bs = 0x10; val upUv = 0x05
        val assertion = WebAuthn.assertionAuthData("example.com", backupEligible = false, backedUp = false)
        assertEquals(upUv, assertion[32].toInt() and 0xff)
        val registration = WebAuthn.registrationAuthData("example.com", ByteArray(16), ByteArray(77), backupEligible = false)
        assertEquals(0, registration[32].toInt() and (be or bs))
        // A vault passkey reports BE, and BS once it is in a backup.
        assertEquals(be or bs, WebAuthn.assertionAuthData("example.com", backupEligible = true, backedUp = true)[32].toInt() and (be or bs))
    }

    /** PRF is enabled at creation, with outputs when the site gave inputs; the outputs come from the secure element. */
    @Test fun prfIsEnabledAtCreationAndAnsweredWithSecureElementOutputs() {
        val create = WebAuthn.parseCreate("""{"rp":{"id":"example.com","name":"Example"},"user":{"id":"dQ","name":"u","displayName":"U"},
            "challenge":"Y2g","pubKeyCredParams":[{"type":"public-key","alg":-7}],
            "extensions":{"prf":{"eval":{"first":"AQ"}}}}""")
        assertTrue(create.prfRequested)
        val registration = JSONObject(WebAuthn.registrationResponse(create, ByteArray(16), "{}".toByteArray(), ByteArray(37),
            ByteArray(91), PasskeyAlgorithm.ES256, prf = null))
        val prf = registration.getJSONObject("clientExtensionResults").getJSONObject("prf")
        assertTrue(prf.getBoolean("enabled"))
        assertFalse(prf.has("results"))
        // With an output for the input given at creation, the site has its key at once.
        val atCreation = JSONObject(WebAuthn.registrationResponse(create, ByteArray(16), "{}".toByteArray(), ByteArray(37),
            ByteArray(91), PasskeyAlgorithm.ES256, PrfOutputs(ByteArray(32) { 3 }, null)))
        assertEquals(B64.encode(ByteArray(32) { 3 }),
            atCreation.getJSONObject("clientExtensionResults").getJSONObject("prf").getJSONObject("results").getString("first"))

        val get = WebAuthn.parseGet("""{"rpId":"example.com","challenge":"Y2g","extensions":{"prf":{"eval":{"first":"AQ"}}}}""")
        // The secure element computes HMAC-SHA-256 over the salt: the same output as a vault passkey's PRF.
        val key = ByteArray(32) { 7 }
        val inChip = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(WebAuthn.prfSalt(get.prfEval!!.first)) }
        assertArrayEquals(WebAuthn.prf(key, get.prfEval!!.first), inChip)
        val assertion = JSONObject(WebAuthn.assertionResponse(ByteArray(16), "{}".toByteArray(), ByteArray(37), ByteArray(70),
            byteArrayOf(9), PrfOutputs(inChip, null)))
        assertEquals(B64.encode(inChip), assertion.getJSONObject("clientExtensionResults").getJSONObject("prf").getJSONObject("results").getString("first"))
        // Not asked for PRF: the answer carries none.
        val plain = JSONObject(WebAuthn.assertionResponse(ByteArray(16), "{}".toByteArray(), ByteArray(37), ByteArray(70), byteArrayOf(9), null))
        assertFalse(plain.getJSONObject("clientExtensionResults").has("prf"))
    }

    /** Only the key system's own errors count as "keys not released", never text a caller can choose. */
    @Test fun keysNotReleasedIsNotTriggeredByCallerText() {
        val name = "KEY_USER_NOT_AUTHENTICATED"
        assertTrue(java.security.ProviderException("Keystore operation failed: $name").isKeysNotReleased())
        assertTrue(RuntimeException("wrapped", java.security.InvalidKeyException(name)).isKeysNotReleased())
        // As in the refusal for an unlinked app, which quotes the requested site and the package name.
        assertFalse(Exception("com.evil.$name is not linked to $name.example (Digital Asset Links)").isKeysNotReleased())
        assertFalse(IllegalArgumentException(name).isKeysNotReleased())
    }

    /** A public key that comes from elsewhere (the Keystore) is encoded like a generated ES256 key. */
    @Test fun externalP256PublicKeyIsEncodedForWebAuthn() {
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val parts = PasskeyKeys.es256Public(pair.public)
        assertArrayEquals(pair.public.encoded, parts.spki)
        val cose = CBORObject.DecodeFromBytes(parts.coseKey)
        assertEquals(2, cose[CBORObject.FromObject(1)].AsInt32())   // kty EC2
        assertEquals(-7, cose[CBORObject.FromObject(3)].AsInt32())  // alg ES256
        assertEquals(1, cose[CBORObject.FromObject(-1)].AsInt32())  // crv P-256
        val x = cose[CBORObject.FromObject(-2)].GetByteString(); val y = cose[CBORObject.FromObject(-3)].GetByteString()
        assertEquals(32, x.size); assertEquals(32, y.size)
        val w = (pair.public as ECPublicKey).w
        assertEquals(w.affineX, java.math.BigInteger(1, x)); assertEquals(w.affineY, java.math.BigInteger(1, y))
        // And a signature made the way the Keystore makes it (SHA256withECDSA, DER) verifies against it.
        val msg = "authData||hash".toByteArray()
        val sig = Signature.getInstance("SHA256withECDSA").run { initSign(pair.private); update(msg); sign() }
        assertTrue(Signature.getInstance("SHA256withECDSA").run { initVerify(pair.public); update(msg); verify(sig) })
        assertEquals(B64.encode(parts.spki), B64.encode(pair.public.encoded))
    }
}
