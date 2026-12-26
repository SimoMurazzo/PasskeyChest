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
import androidx.compose.material3.AlertDialog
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
                    title = { WoodTitle("Passkey storage", wood) },
                    navigationIcon = {
                        IconButton(onClick = onBack) { TopBarIcon(R.drawable.ic_arrow_back, "Back", wood) }
                    },
                )
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
                Text(
                    "Where the private key of a new passkey is kept. Passkeys you already have stay where they are.",
                    style = note,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp).woodTextRelief(wood),
                )
                Section("New passkeys", wood, seed = 48.7f) {
                    for (option in StorageMode.entries) {
                        Item(
                            wood, option.icon, if (option == StorageMode.Vault) "${option.label} (default)" else option.label, option.summary, enabled = true,
                            onClick = { mode = option; StorageMode.save(context, option) },
                            role = Role.RadioButton,
                        ) {
                            if (mode == option) WoodIcon(R.drawable.ic_check, "Selected", wood) else Spacer(Modifier.size(24.dp))
                        }
                    }
                }
                Text(
                    "A passkey in the secure element can't be exported. If this phone is lost or reset, or the app is " +
                        "removed, that passkey is gone, along with anything a site encrypted with it, so keep another way into " +
                        "those accounts. These passkeys use P-256, which a site must accept. When a site asks one for an " +
                        "encryption key (PRF), signing in takes a second confirmation: the secure element approves one " +
                        "operation at a time.",
                    style = note,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp).woodTextRelief(wood),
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
 * element. Always a Material dialog: it appears over the browser or app that asked, not in the chest.
 */
@Composable
fun StorageChoiceDialog(
    rpId: String,
    vaultAlgorithm: PasskeyAlgorithm,
    onChoose: (secureElement: Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Where to keep this passkey?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("For $rpId")
                Choice(StorageMode.Vault.label, "${vaultAlgorithm.label}. Included when you export a backup.") { onChoose(false) }
                Choice(StorageMode.SecureElement.label, "ECDSA P-256. Never leaves this phone's secure element and can't be exported.") { onChoose(true) }
            }
        },
        confirmButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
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
