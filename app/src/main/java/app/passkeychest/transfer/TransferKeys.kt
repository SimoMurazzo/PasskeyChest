package app.passkeychest.transfer

import app.passkeychest.crypto.PasskeyAlgorithm
import app.passkeychest.crypto.PasskeyKeys
import org.bouncycastle.asn1.ASN1ObjectIdentifier
import org.bouncycastle.asn1.ASN1OctetString
import org.bouncycastle.asn1.ASN1Primitive
import org.bouncycastle.asn1.ASN1Sequence
import org.bouncycastle.asn1.ASN1TaggedObject
import org.bouncycastle.asn1.pkcs.PrivateKeyInfo
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters

/**
 * Converts between the keys as PasskeyChest stores them (see GeneratedKey) and PKCS#8, the only
 * form the Credential Exchange Format has. ECDSA and RSA keys are stored as PKCS#8 already; Ed25519
 * keys and ML-DSA seeds are 32 bytes here, and PKCS#8 puts a fixed header in front of them.
 */
internal object TransferKeys {
    class Key(val alg: PasskeyAlgorithm, val privateKey: ByteArray)

    private const val EC = "1.2.840.10045.2.1"
    private const val P256 = "1.2.840.10045.3.1.7"
    private const val P384 = "1.3.132.0.34"
    private const val RSA = "1.2.840.113549.1.1.1"
    private const val ED25519 = "1.3.101.112"
    private const val ML_DSA_44 = "2.16.840.1.101.3.4.3.17"
    private const val ML_DSA_65 = "2.16.840.1.101.3.4.3.18"
    private const val ML_DSA_87 = "2.16.840.1.101.3.4.3.19"

    /** The PKCS#8 form of [privateKey]: always a new array, for the caller to wipe. */
    fun toPkcs8(alg: PasskeyAlgorithm, privateKey: ByteArray): ByteArray = when (alg) {
        PasskeyAlgorithm.ES256, PasskeyAlgorithm.ES384, PasskeyAlgorithm.RS256 -> privateKey.copyOf()
        // RFC 8410: the key is an OCTET STRING inside the private key field.
        PasskeyAlgorithm.EDDSA, PasskeyAlgorithm.ED25519 -> hex("302e020100300506032b657004220420") + privateKey
        // RFC 9881, in its seed-only form: [0] holds the 32-byte seed.
        PasskeyAlgorithm.ML_DSA_44 -> mlDsaHeader(17) + privateKey
        PasskeyAlgorithm.ML_DSA_65 -> mlDsaHeader(18) + privateKey
        PasskeyAlgorithm.ML_DSA_87 -> mlDsaHeader(19) + privateKey
    }

    private fun mlDsaHeader(parameterSet: Int) = hex("3034020100300b06096086480165030403%02x04228020".format(parameterSet))

    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    /**
     * The key in [pkcs8] as PasskeyChest stores it, or null if it is damaged or of a kind this app
     * can't sign with. PKCS#8 doesn't say which of the two identifiers for Ed25519 the site knows;
     * EdDSA is the one most of them list, and both sign alike.
     */
    fun fromPkcs8(pkcs8: ByteArray): Key? = runCatching {
        val info = PrivateKeyInfo.getInstance(pkcs8)
        when (val kind = info.privateKeyAlgorithm.algorithm.id) {
            // The curve is checked by name: others have keys of the same size.
            EC -> when ((info.privateKeyAlgorithm.parameters as? ASN1ObjectIdentifier)?.id) {
                P256 -> Key(PasskeyAlgorithm.ES256, pkcs8.copyOf())
                P384 -> Key(PasskeyAlgorithm.ES384, pkcs8.copyOf())
                else -> null
            }
            RSA -> Key(PasskeyAlgorithm.RS256, pkcs8.copyOf())
            ED25519 -> Key(PasskeyAlgorithm.EDDSA, ASN1OctetString.getInstance(info.privateKey.octets).octets.copyOf())
            ML_DSA_44, ML_DSA_65, ML_DSA_87 -> {
                val alg = when (kind) {
                    ML_DSA_44 -> PasskeyAlgorithm.ML_DSA_44
                    ML_DSA_65 -> PasskeyAlgorithm.ML_DSA_65
                    else -> PasskeyAlgorithm.ML_DSA_87
                }
                mlDsaSeed(alg, info.privateKey.octets)?.let { Key(alg, it) }
            }
            else -> null
        }?.takeIf { key ->
            PasskeyKeys.isWellFormedPrivateKey(key.alg, key.privateKey).also { if (!it) key.privateKey.fill(0) }
        }
    }.getOrNull()

    /** The seed: alone, or together with the expanded key made from it. An expanded key alone can't be stored here. */
    private fun mlDsaSeed(alg: PasskeyAlgorithm, privateKey: ByteArray): ByteArray? =
        when (val form = ASN1Primitive.fromByteArray(privateKey)) {
            is ASN1TaggedObject -> if (form.tagNo == 0) ASN1OctetString.getInstance(form, false).octets.copyOf() else null
            is ASN1Sequence -> {
                val seed = ASN1OctetString.getInstance(form.getObjectAt(0)).octets.copyOf()
                val expanded = ASN1OctetString.getInstance(form.getObjectAt(1)).octets
                seed.takeIf { it.size == 32 && MLDSAPrivateKeyParameters(alg.mldsa!!, it.copyOf()).encoded.contentEquals(expanded) }
            }
            else -> null
        }
}
