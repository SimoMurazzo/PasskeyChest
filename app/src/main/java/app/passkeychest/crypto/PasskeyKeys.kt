package app.passkeychest.crypto

import com.upokecenter.cbor.CBORObject
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.MLDSAParameters
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.bouncycastle.crypto.signers.MLDSASigner
import org.bouncycastle.crypto.util.SubjectPublicKeyInfoFactory
import org.bouncycastle.util.BigIntegers
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec

/**
 * Passkey signature algorithms, identified by their COSE algorithm numbers.
 * ES256 uses the platform JCA provider; Ed25519 (RFC 8032) and ML-DSA (FIPS 204) use
 * BouncyCastle. ML-DSA keys use the COSE "AKP" key type from draft-ietf-cose-dilithium.
 */
enum class PasskeyAlgorithm(val cose: Int, val label: String, internal val mldsa: MLDSAParameters?) {
    ES256(-7, "ECDSA P-256", null),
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
 * @param privateKey PKCS#8 DER for ES256, the 32-byte RFC 8032 private key for Ed25519, the
 *   32-byte FIPS 204 seed for ML-DSA.
 * @param coseKey COSE_Key encoding of the public key (for the attested credential data).
 * @param spki X.509 SubjectPublicKeyInfo DER of the public key (for getPublicKey() in browsers).
 */
class GeneratedKey(val privateKey: ByteArray, val coseKey: ByteArray, val spki: ByteArray)

object PasskeyKeys {
    private const val COSE_KTY = 1
    private const val COSE_ALG = 3
    private const val COSE_KTY_EC2 = 2
    private const val COSE_KTY_AKP = 7
    private const val COSE_KTY_OKP = 1
    private const val COSE_CRV_P256 = 1
    private const val COSE_CRV_ED25519 = 6

    fun generate(alg: PasskeyAlgorithm): GeneratedKey = when (val params = alg.mldsa) {
        null -> if (alg == PasskeyAlgorithm.ES256) generateEs256() else generateEd25519(alg)
        else -> {
            val seed = Aead.randomBytes(32)
            val pub = MLDSAPrivateKeyParameters(params, seed).publicKeyParameters
            val cose = CBORObject.NewMap()
                .Add(COSE_KTY, COSE_KTY_AKP)
                .Add(COSE_ALG, alg.cose)
                .Add(-1, pub.encoded) // "pub"
            GeneratedKey(seed, Cbor.encode(cose), SubjectPublicKeyInfoFactory.createSubjectPublicKeyInfo(pub).encoded)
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

    private fun generateEs256(): GeneratedKey {
        val kp = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"), Aead.random)
        }.generateKeyPair()
        val w = (kp.public as ECPublicKey).w
        val cose = CBORObject.NewMap()
            .Add(COSE_KTY, COSE_KTY_EC2)
            .Add(COSE_ALG, PasskeyAlgorithm.ES256.cose)
            .Add(-1, COSE_CRV_P256)
            .Add(-2, BigIntegers.asUnsignedByteArray(32, w.affineX))
            .Add(-3, BigIntegers.asUnsignedByteArray(32, w.affineY))
        return GeneratedKey(kp.private.encoded, Cbor.encode(cose), kp.public.encoded)
    }

    /** Signs [data] (authenticatorData || clientDataHash) as WebAuthn expects for [alg]. */
    fun sign(alg: PasskeyAlgorithm, privateKey: ByteArray, data: ByteArray): ByteArray =
        when (val params = alg.mldsa) {
            null if alg != PasskeyAlgorithm.ES256 -> Ed25519Signer().run {
                init(true, Ed25519PrivateKeyParameters(privateKey, 0)) // PureEdDSA over the data
                update(data, 0, data.size)
                generateSignature()
            }
            null -> Signature.getInstance("SHA256withECDSA").run {
                initSign(KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(privateKey)))
                update(data)
                sign() // ASN.1 DER, as required for COSE -7 in WebAuthn
            }
            else -> MLDSASigner().run {
                // A copy: BouncyCastle keeps the array it is given as the seed, and destroy() below
                // clears it, which would zero the caller's private key.
                val key = MLDSAPrivateKeyParameters(params, privateKey.clone())
                try {
                    init(true, key) // pure ML-DSA, empty context
                    update(data, 0, data.size)
                    generateSignature()
                } finally {
                    key.destroy()
                }
            }
        }
}

object Cbor {
    private val CTAP2 = com.upokecenter.cbor.CBOREncodeOptions("ctap2canonical=true")
    fun encode(obj: CBORObject): ByteArray = obj.EncodeToBytes(CTAP2)
}
