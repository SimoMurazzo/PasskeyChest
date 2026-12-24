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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.edit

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
    "PasskeyChest is an independent project. It was written with the help of AI coding tools, " +
        "and it has not been reviewed or audited by professional security engineers or cryptographers.",
    "It may contain mistakes that make your passkeys less secure than they appear, or that cause " +
        "them to be lost. Use it with that in mind.",
    "To stay safe, keep another way to sign in to your important accounts, and avoid using it for critical " +
        "services until a thorough validation is performed.",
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
                "Before you start",
                style = wood?.style(MaterialTheme.typography.headlineSmall)
                    ?: MaterialTheme.typography.headlineSmall.copy(color = MaterialTheme.colorScheme.onBackground),
                modifier = Modifier.padding(horizontal = 16.dp).woodTextRelief(wood),
            )
            // Not clickable, so not on a plank: straight on the background like the other help texts.
            PARAGRAPHS.forEach {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        color = wood?.textSecondary ?: MaterialTheme.colorScheme.onSurfaceVariant),
                    modifier = Modifier.padding(horizontal = 16.dp).woodTextRelief(wood),
                )
            }
            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                if (wood != null) WoodButton("I understand", wood, onAccept)
                else Button(onClick = onAccept, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) { Text("I understand") }
            }
        }
    }
}
