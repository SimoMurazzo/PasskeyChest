package app.passkeychest.crypto

import com.upokecenter.cbor.CBORObject
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.MLDSAParameters
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters
import org.bouncycastle.crypto.params.ParametersWithRandom
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.bouncycastle.crypto.signers.MLDSASigner
import org.bouncycastle.crypto.util.SubjectPublicKeyInfoFactory
import org.bouncycastle.util.BigIntegers
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PublicKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.RSAKeyGenParameterSpec

/**
 * Passkey signature algorithms, identified by their COSE algorithm numbers.
 * ES256, ES384 and RS256 use the platform JCA provider; Ed25519 (RFC 8032) and ML-DSA (FIPS 204) use
 * BouncyCastle. ML-DSA keys use the COSE "AKP" key type from draft-ietf-cose-dilithium.
 */
enum class PasskeyAlgorithm(val cose: Int, val label: String, internal val mldsa: MLDSAParameters?) {
    ES256(-7, "ECDSA P-256", null),
    /** ECDSA on P-384 with SHA-384 (COSE "ES384"). */
    ES384(-35, "ECDSA P-384", null),
    /** RSASSA-PKCS1-v1_5 with SHA-256 (COSE "RS256"), always with a 3072-bit key here. */
    RS256(-257, "RSA-3072", null),
    /** "EdDSA", the identifier most relying parties list for Ed25519. */
    EDDSA(-8, "Ed25519", null),
    /** Fully specified Ed25519 (RFC 9864). Same keys and signatures as [EDDSA]. */
    ED25519(-19, "Ed25519", null),
    ML_DSA_44(-48, "ML-DSA-44", MLDSAParameters.ml_dsa_44),
    ML_DSA_65(-49, "ML-DSA-65", MLDSAParameters.ml_dsa_65),
    ML_DSA_87(-50, "ML-DSA-87", MLDSAParameters.ml_dsa_87);

    /** ML-DSA (FIPS 204): resistant to attacks by quantum computers. */
    val postQuantum: Boolean get() = mldsa != null

    companion object {
        fun fromCose(alg: Int): PasskeyAlgorithm? = entries.firstOrNull { it.cose == alg }
    }
}

/**
 * A freshly generated passkey key pair.
 * @param privateKey PKCS#8 DER for ES256, ES384 and RS256, the 32-byte RFC 8032 private key for Ed25519, the
 *   32-byte FIPS 204 seed for ML-DSA.
 * @param coseKey COSE_Key encoding of the public key (for the attested credential data).
 * @param spki X.509 SubjectPublicKeyInfo DER of the public key (for getPublicKey() in browsers).
 */
class GeneratedKey(val privateKey: ByteArray, val coseKey: ByteArray, val spki: ByteArray)

/** A public key as WebAuthn needs it: COSE_Key and X.509 SubjectPublicKeyInfo DER. */
class PublicKeyParts(val coseKey: ByteArray, val spki: ByteArray)

/** An ECDSA curve as COSE and the platform JCA name it. */
private class EcCurve(val jcaName: String, val coseCrv: Int, val coordinateBytes: Int, val signature: String)

private val P256 = EcCurve("secp256r1", coseCrv = 1, coordinateBytes = 32, signature = "SHA256withECDSA")
private val P384 = EcCurve("secp384r1", coseCrv = 2, coordinateBytes = 48, signature = "SHA384withECDSA")

private val PasskeyAlgorithm.ecCurve: EcCurve?
    get() = when (this) {
        PasskeyAlgorithm.ES256 -> P256
        PasskeyAlgorithm.ES384 -> P384
        else -> null
    }

object PasskeyKeys {
    private const val COSE_KTY = 1
    private const val COSE_ALG = 3
    private const val COSE_KTY_EC2 = 2
    private const val COSE_KTY_RSA = 3
    const val RSA_BITS = 3072
    private const val COSE_KTY_AKP = 7
    private const val COSE_KTY_OKP = 1
    private const val COSE_CRV_ED25519 = 6

    fun generate(alg: PasskeyAlgorithm): GeneratedKey {
        alg.ecCurve?.let { return generateEc(alg, it) }
        if (alg == PasskeyAlgorithm.RS256) return generateRsa()
        val params = alg.mldsa ?: return generateEd25519(alg)
        return run {
            val seed = Aead.randomBytes(32)
            // A copy: destroy() below clears the array the key was given, and the seed is returned.
            val expanded = MLDSAPrivateKeyParameters(params, seed.clone())
            try {
                // Encoded before the private key is destroyed, in case they share arrays.
                val pub = expanded.publicKeyParameters
                val cose = CBORObject.NewMap()
                    .Add(COSE_KTY, COSE_KTY_AKP)
                    .Add(COSE_ALG, alg.cose)
                    .Add(-1, pub.encoded) // "pub"
                GeneratedKey(seed, Cbor.encode(cose), SubjectPublicKeyInfoFactory.createSubjectPublicKeyInfo(pub).encoded)
            } finally {
                expanded.destroy()
            }
        }
    }

    private fun generateEd25519(alg: PasskeyAlgorithm): GeneratedKey {
        val priv = Ed25519PrivateKeyParameters(Aead.random)
        val pub = priv.generatePublicKey()
        val cose = CBORObject.NewMap()
            .Add(COSE_KTY, COSE_KTY_OKP)
            .Add(COSE_ALG, alg.cose)
            .Add(-1, COSE_CRV_ED25519)
            .Add(-2, pub.encoded) // "x"
        return GeneratedKey(priv.encoded, Cbor.encode(cose), SubjectPublicKeyInfoFactory.createSubjectPublicKeyInfo(pub).encoded)
    }

    /** RSA-3072 with the usual public exponent 65537. Takes about a second on a phone. */
    private fun generateRsa(): GeneratedKey {
        val kp = KeyPairGenerator.getInstance("RSA").apply {
            initialize(RSAKeyGenParameterSpec(RSA_BITS, RSAKeyGenParameterSpec.F4), Aead.random)
        }.generateKeyPair()
        val pub = kp.public as RSAPublicKey
        val cose = CBORObject.NewMap()
            .Add(COSE_KTY, COSE_KTY_RSA)
            .Add(COSE_ALG, PasskeyAlgorithm.RS256.cose)
            .Add(-1, BigIntegers.asUnsignedByteArray(pub.modulus))        // "n"
            .Add(-2, BigIntegers.asUnsignedByteArray(pub.publicExponent)) // "e"
        return GeneratedKey(kp.private.encoded, Cbor.encode(cose), kp.public.encoded)
    }

    private fun generateEc(alg: PasskeyAlgorithm, curve: EcCurve): GeneratedKey {
        val kp = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec(curve.jcaName), Aead.random)
        }.generateKeyPair()
        return GeneratedKey(kp.private.encoded, ecCoseKey(alg, curve, kp.public as ECPublicKey), kp.public.encoded)
    }

    private fun ecCoseKey(alg: PasskeyAlgorithm, curve: EcCurve, pub: ECPublicKey): ByteArray = Cbor.encode(
        CBORObject.NewMap()
            .Add(COSE_KTY, COSE_KTY_EC2)
            .Add(COSE_ALG, alg.cose)
            .Add(-1, curve.coseCrv)
            .Add(-2, BigIntegers.asUnsignedByteArray(curve.coordinateBytes, pub.w.affineX))
            .Add(-3, BigIntegers.asUnsignedByteArray(curve.coordinateBytes, pub.w.affineY)),
    )

    /**
     * The public half of a P-256 key whose private half stays in the secure element (see
     * [HardwareKeys.generatePasskey]), encoded as for a generated ES256 key.
     */
    fun es256Public(pub: PublicKey): PublicKeyParts = PublicKeyParts(ecCoseKey(PasskeyAlgorithm.ES256, P256, pub as ECPublicKey), pub.encoded)

    /**
     * Whether [privateKey] has the form this app stores for [alg]: PKCS#8 on the right curve for
     * ECDSA, PKCS#8 with a 3072-bit modulus for RSA, 32 bytes for Ed25519 and for the ML-DSA seed. For keys that come from a backup file.
     */
    fun isWellFormedPrivateKey(alg: PasskeyAlgorithm, privateKey: ByteArray): Boolean = when (alg) {
        PasskeyAlgorithm.ES256, PasskeyAlgorithm.ES384 -> runCatching {
            val key = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(privateKey)) as java.security.interfaces.ECPrivateKey
            key.params.curve.field.fieldSize == if (alg == PasskeyAlgorithm.ES256) 256 else 384
        }.getOrDefault(false)
        PasskeyAlgorithm.RS256 -> runCatching {
            (KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(privateKey)) as RSAPrivateKey).modulus.bitLength() == RSA_BITS
        }.getOrDefault(false)
        else -> privateKey.size == 32
    }

    /** Signs [data] (authenticatorData || clientDataHash) as WebAuthn expects for [alg]. */
    fun sign(alg: PasskeyAlgorithm, privateKey: ByteArray, data: ByteArray): ByteArray {
        val curve = alg.ecCurve
        val params = alg.mldsa
        return when {
            curve != null -> Signature.getInstance(curve.signature).run {
                initSign(KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(privateKey)))
                update(data)
                sign() // ASN.1 DER, as required for COSE -7 and -35 in WebAuthn
            }
            alg == PasskeyAlgorithm.RS256 -> Signature.getInstance("SHA256withRSA").run {
                initSign(KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(privateKey)))
                update(data)
                sign()
            }
            params == null -> Ed25519Signer().run {
                init(true, Ed25519PrivateKeyParameters(privateKey, 0)) // PureEdDSA over the data
                update(data, 0, data.size)
                generateSignature()
            }
            else -> MLDSASigner().run {
                // A copy: BouncyCastle keeps the array it is given as the seed, and destroy() below
                // clears it, which would zero the caller's private key.
                val key = MLDSAPrivateKeyParameters(params, privateKey.clone())
                try {
                    // Pure ML-DSA, empty context. With fresh randomness (FIPS 204's default, "hedged"
                    // signing): without it BouncyCastle signs deterministically, which is allowed
                    // but gives up the protection randomness adds against fault attacks.
                    init(true, ParametersWithRandom(key, Aead.random))
                    update(data, 0, data.size)
                    generateSignature()
                } finally {
                    key.destroy()
                }
            }
        }
    }
}

object Cbor {
    private val CTAP2 = com.upokecenter.cbor.CBOREncodeOptions("ctap2canonical=true")
    fun encode(obj: CBORObject): ByteArray = obj.EncodeToBytes(CTAP2)
}
