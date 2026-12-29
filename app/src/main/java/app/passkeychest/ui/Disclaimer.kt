package app.passkeychest.ui

import android.content.Context
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import app.passkeychest.R
import app.passkeychest.crypto.HardwareKeys

/** First-launch notice about the app's origin and lack of professional review. Shown until accepted. */
object Disclaimer {
    private const val FILE = "ui"
    /** Bump the suffix if the text changes materially, so everyone sees the new version once. */
    private const val KEY = "disclaimer_accepted_v1"

    fun accepted(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun accept(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putBoolean(KEY, true) }
}

private val PARAGRAPHS = listOf(
    R.string.settings_disclaimer_paragraph_1,
    R.string.settings_disclaimer_paragraph_2,
    R.string.settings_disclaimer_paragraph_3,
)

/** With [wood] (the default look): chest interior, carved title, text on the wood, wooden button. */
@Composable
fun DisclaimerScreen(wood: WoodPalette?, onAccept: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        if (wood != null) Box(Modifier.fillMaxSize().chestInterior(wood))
        else Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.settings_disclaimer_title),
                style = wood?.style(MaterialTheme.typography.headlineSmall)
                    ?: MaterialTheme.typography.headlineSmall.copy(color = MaterialTheme.colorScheme.onBackground),
                modifier = Modifier.padding(horizontal = 16.dp).woodTextRelief(wood),
            )
            // Not clickable, so not on a plank: straight on the background like the other help texts.
            // The TEE edition also says where its keys are.
            val paragraphs = if (HardwareKeys.KEYS_IN_TEE) PARAGRAPHS + R.string.settings_disclaimer_tee else PARAGRAPHS
            paragraphs.forEach {
                Text(
                    stringResource(it),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        color = wood?.textSecondary ?: MaterialTheme.colorScheme.onSurfaceVariant),
                    modifier = Modifier.padding(horizontal = 16.dp).woodTextRelief(wood),
                )
            }
            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                val accept = stringResource(R.string.settings_disclaimer_accept)
                if (wood != null) WoodButton(accept, wood, onAccept)
                else FilledTonalButton(onClick = onAccept, colors = deeperTonalColors()) { Text(accept) }
            }
        }
    }
}
