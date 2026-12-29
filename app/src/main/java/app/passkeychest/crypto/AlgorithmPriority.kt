package app.passkeychest.crypto

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.content.edit
import app.passkeychest.R

/** What an algorithm is for; shown as a badge next to it. The ranking itself is free. */
enum class AlgorithmTier(@StringRes val labelRes: Int) {
    /** ML-DSA: secure against quantum computers. */
    PostQuantum(R.string.settings_tier_post_quantum),
    /** P-384 and RSA-3072: for sites not yet on post-quantum. */
    Classical(R.string.settings_tier_classical),
    /** P-256 and Ed25519: what nearly every site accepts. */
    Legacy(R.string.settings_tier_legacy),
}

/**
 * The algorithms a user can rank, in the default order. Ed25519 covers both of its COSE
 * identifiers ("EdDSA" and the fully specified one), which share keys and signatures.
 */
enum class AlgorithmOption(
    internal val key: String,
    val label: String,
    /** One-line description; [label] is the algorithm's name and is not translated. */
    @StringRes val summaryRes: Int,
    val algorithms: List<PasskeyAlgorithm>,
    val tier: AlgorithmTier,
) {
    ML_DSA_87("ml-dsa-87", "ML-DSA-87", R.string.settings_algorithm_ml_dsa_87_summary, listOf(PasskeyAlgorithm.ML_DSA_87), AlgorithmTier.PostQuantum),
    ML_DSA_65("ml-dsa-65", "ML-DSA-65", R.string.settings_algorithm_ml_dsa_65_summary, listOf(PasskeyAlgorithm.ML_DSA_65), AlgorithmTier.PostQuantum),
    ML_DSA_44("ml-dsa-44", "ML-DSA-44", R.string.settings_algorithm_ml_dsa_44_summary, listOf(PasskeyAlgorithm.ML_DSA_44), AlgorithmTier.PostQuantum),
    // P-384 above RSA-3072: stronger and lighter where a site offers both (see ARCHITECTURE.md).
    ES384("es384", "ECDSA P-384", R.string.settings_algorithm_es384_summary, listOf(PasskeyAlgorithm.ES384), AlgorithmTier.Classical),
    RS256("rs256", "RSA-3072", R.string.settings_algorithm_rs256_summary, listOf(PasskeyAlgorithm.RS256), AlgorithmTier.Classical),
    ES256("es256", "ECDSA P-256", R.string.settings_algorithm_es256_summary, listOf(PasskeyAlgorithm.ES256), AlgorithmTier.Legacy),
    ED25519("ed25519", "Ed25519", R.string.settings_algorithm_ed25519_summary, listOf(PasskeyAlgorithm.EDDSA, PasskeyAlgorithm.ED25519), AlgorithmTier.Legacy);

    companion object {
        val DEFAULT: List<AlgorithmOption> = entries.toList()
    }
}

/**
 * The user's ranking of [AlgorithmOption]s, used when a site offers more than one. Not secret, so
 * it lives in plain preferences, readable by the provider without unlocking the vault.
 */
object AlgorithmPriority {
    private const val FILE = "algorithms"
    private const val KEY = "order"

    fun load(context: Context): List<AlgorithmOption> =
        parse(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null))

    fun save(context: Context, order: List<AlgorithmOption>) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putString(KEY, order.joinToString(",") { it.key }) }

    /** The saved order, or the default when it isn't exactly today's options, each once. */
    internal fun parse(stored: String?): List<AlgorithmOption> {
        val ranked = stored.orEmpty().split(',').mapNotNull { k -> AlgorithmOption.entries.firstOrNull { it.key == k } }
        return if (ranked.size == AlgorithmOption.DEFAULT.size && ranked.toSet().size == ranked.size) ranked else AlgorithmOption.DEFAULT
    }
}
