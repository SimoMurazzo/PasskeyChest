package app.passkeychest.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.passkeychest.R
import app.passkeychest.crypto.PasskeyAlgorithm
import app.passkeychest.crypto.StorageMode

/**
 * Chooses where new passkeys keep their private key. The change is saved at once; the provider
 * reads it when a site asks for a passkey.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StorageScreen(wood: WoodPalette?, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var mode by remember { mutableStateOf(StorageMode.load(context)) }
    val note = MaterialTheme.typography.bodyLarge.copy(color = wood?.textSecondary ?: MaterialTheme.colorScheme.onSurfaceVariant)

    Box(Modifier.fillMaxSize()) {
        if (wood != null) Box(Modifier.fillMaxSize().chestInterior(wood))
        Scaffold(
            containerColor = if (wood != null) Color.Transparent else MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = woodTopBarColors(wood),
                    title = { WoodTitle(stringResource(R.string.settings_passkey_storage), wood) },
                    navigationIcon = {
                        IconButton(onClick = onBack) { TopBarIcon(R.drawable.ic_arrow_back, stringResource(R.string.settings_back), wood) }
                    },
                )
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.settings_storage_intro),
                    style = note,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp).woodTextRelief(wood),
                )
                Section(stringResource(R.string.settings_storage_section_new), wood, seed = 48.7f) {
                    for (option in StorageMode.entries) {
                        Item(
                            wood, option.icon, if (option == StorageMode.Vault) stringResource(R.string.settings_storage_default, option.label) else option.label, option.summary, enabled = true,
                            onClick = { mode = option; StorageMode.save(context, option) },
                            role = Role.RadioButton,
                        ) {
                            if (mode == option) WoodIcon(R.drawable.ic_check, stringResource(R.string.settings_storage_selected), wood) else Spacer(Modifier.size(24.dp * pictureScale()))
                        }
                    }
                }
                // Two paragraphs, 16 dp apart like the disclaimer's.
                Text(
                    stringResource(R.string.settings_storage_note),
                    style = note,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp).woodTextRelief(wood),
                )
                Text(
                    stringResource(R.string.settings_storage_note_p256),
                    style = note,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp).woodTextRelief(wood),
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

private val StorageMode.icon: Int
    get() = when (this) {
        StorageMode.Vault -> R.drawable.ic_lock
        StorageMode.SecureElement -> R.drawable.ic_memory
        StorageMode.Ask -> R.drawable.ic_tune
    }

/**
 * Asked while a passkey is being created, when the user chose to be asked: the vault, with
 * [vaultAlgorithm], exportable, or the secure element. [onChoose] gets true for the secure
 * element. Without [secureElementAvailable] (the site doesn't accept P-256) only the vault is
 * offered, and the dialog says why. Always a Material dialog: it appears over the browser or app
 * that asked, not in the chest.
 */
@Composable
fun StorageChoiceDialog(
    rpId: String,
    vaultAlgorithm: PasskeyAlgorithm,
    secureElementAvailable: Boolean,
    onChoose: (secureElement: Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    // The shared dialog in its Material form (no wood palette): it appears over the browser or app that asked.
    ChestDialog(
        wood = null,
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.settings_storage_choice_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.settings_storage_choice_for, rpId))
                Choice(StorageMode.Vault.label, stringResource(R.string.settings_storage_choice_vault_summary, vaultAlgorithm.label)) { onChoose(false) }
                if (secureElementAvailable) {
                    Choice(StorageMode.SecureElement.label, stringResource(R.string.settings_storage_choice_secure_element_summary)) { onChoose(true) }
                } else Text(stringResource(R.string.settings_storage_choice_no_p256, rpId))
            }
        },
        confirmButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.settings_cancel)) } },
    )
}

/** A short explanation over the browser or app that asked, with a single button to close it. */
@Composable
fun NoticeDialog(title: String, text: String, onDismiss: () -> Unit) {
    ChestDialog(
        wood = null,
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_ok)) } },
    )
}

/** Shown when "Secure element only" stops a registration, so the user knows why nothing was created. */
@Composable
fun StorageRefusedDialog(rpId: String, onDismiss: () -> Unit) {
    ChestDialog(
        wood = null,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_storage_refused_title)) },
        text = { Text(stringResource(R.string.settings_storage_refused_text, rpId)) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_ok)) } },
    )
}

@Composable
private fun Choice(title: String, summary: String, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(summary, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
