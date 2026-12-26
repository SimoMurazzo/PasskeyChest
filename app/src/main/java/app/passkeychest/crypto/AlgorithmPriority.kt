package app.passkeychest.crypto

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.content.edit
import app.passkeychest.R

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
) {
    ML_DSA_87("ml-dsa-87", "ML-DSA-87", R.string.settings_algorithm_ml_dsa_87_summary, listOf(PasskeyAlgorithm.ML_DSA_87)),
    ML_DSA_65("ml-dsa-65", "ML-DSA-65", R.string.settings_algorithm_ml_dsa_65_summary, listOf(PasskeyAlgorithm.ML_DSA_65)),
    ML_DSA_44("ml-dsa-44", "ML-DSA-44", R.string.settings_algorithm_ml_dsa_44_summary, listOf(PasskeyAlgorithm.ML_DSA_44)),
    ES384("es384", "ECDSA P-384", R.string.settings_algorithm_es384_summary, listOf(PasskeyAlgorithm.ES384)),
    ES256("es256", "ECDSA P-256", R.string.settings_algorithm_es256_summary, listOf(PasskeyAlgorithm.ES256)),
    ED25519("ed25519", "Ed25519", R.string.settings_algorithm_ed25519_summary, listOf(PasskeyAlgorithm.EDDSA, PasskeyAlgorithm.ED25519));

    val postQuantum: Boolean get() = algorithms.any { it.postQuantum }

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

    /**
     * Unknown or repeated keys are dropped. An option missing from [stored] (one added in an app
     * update after the order was saved) goes just before the option that follows it in the
     * default order, so P-384 lands above P-256 wherever the user put P-256; with no such
     * option it goes last.
     */
    internal fun parse(stored: String?): List<AlgorithmOption> {
        val ranked = stored.orEmpty().split(',')
            .mapNotNull { k -> AlgorithmOption.entries.firstOrNull { it.key == k.trim() } }
            .distinct()
            .toMutableList()
        val default = AlgorithmOption.DEFAULT
        for (missing in default.filter { it !in ranked }) {
            val next = default.drop(default.indexOf(missing) + 1).firstOrNull { it in ranked }
            if (next == null) ranked += missing else ranked.add(ranked.indexOf(next), missing)
        }
        return ranked
    }
}
