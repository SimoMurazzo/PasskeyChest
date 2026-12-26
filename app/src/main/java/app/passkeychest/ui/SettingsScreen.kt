package app.passkeychest.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.passkeychest.R
import app.passkeychest.crypto.StorageMode

/** The settings page. Dialogs stay owned by [App]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(
    snackbar: SnackbarHostState,
    busy: Boolean,
    hasBackupPassword: Boolean,
    fetchIcons: Boolean,
    providerEnabled: Boolean,
    onBack: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onRotate: () -> Unit,
    onToggleIcons: () -> Unit,
    onProviderSettings: () -> Unit,
    /** The algorithm new passkeys prefer, shown under the entry to the priority page. */
    firstAlgorithm: String,
    onAlgorithms: () -> Unit,
    /** Where new passkeys are kept, shown under the entry to the storage page. */
    storageMode: StorageMode,
    onStorage: () -> Unit,
    onCredits: () -> Unit,
    /** Non-null when the wooden chest look is on. */
    wood: WoodPalette?,
    onToggleMaterial: () -> Unit,
) {
    BackHandler(onBack = onBack)
    Box(Modifier.fillMaxSize()) {
        if (wood != null) Box(Modifier.fillMaxSize().chestInterior(wood))
        Scaffold(
            containerColor = if (wood != null) Color.Transparent else MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = woodTopBarColors(wood),
                    title = { WoodTitle("Settings", wood) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            TopBarIcon(R.drawable.ic_arrow_back, "Back", wood)
                        }
                    },
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

                Section("Backup", wood, seed = 11.3f, first = true) {
                    Item(wood, R.drawable.ic_upload, "Export backup",
                        if (hasBackupPassword) "Encrypted with your backup passphrase"
                        else "You'll get a new passphrase to write down first",
                        enabled = !busy, onClick = onExport)
                    Item(wood, R.drawable.ic_download, "Import backup", "Adds passkeys from a backup file",
                        enabled = !busy, onClick = onImport)
                    if (hasBackupPassword) {
                        Item(wood, R.drawable.ic_autorenew, "Rotate backup passphrase", "Future backups use a new passphrase",
                            enabled = !busy, onClick = onRotate)
                    }
                }

                Section("Appearance", wood, seed = 27.9f) {
                    Item(wood, R.drawable.ic_palette, "Use Material theme",
                        "Colours from your wallpaper, instead of the wooden chest",
                        enabled = true, onClick = onToggleMaterial, role = Role.Switch) {
                        if (wood != null) WoodSwitch(checked = false, p = wood)
                        else Switch(checked = true, onCheckedChange = null)
                    }
                    Item(wood, R.drawable.ic_image, "Fetch site icons",
                        "When you create a passkey, download the site's icon from the site itself",
                        enabled = !busy, onClick = onToggleIcons, role = Role.Switch) {
                        if (wood != null) WoodSwitch(checked = fetchIcons, p = wood, enabled = !busy)
                        else Switch(checked = fetchIcons, onCheckedChange = null, enabled = !busy)
                    }
                }

                Section("System", wood, seed = 41.6f) {
                    Item(wood, R.drawable.ic_tune, "Passkey provider settings",
                        if (providerEnabled) "PasskeyChest is enabled" else "PasskeyChest isn't enabled yet",
                        enabled = true, onClick = onProviderSettings)
                }

                Section("Advanced", wood, seed = 5.7f) {
                    Item(wood, R.drawable.ic_memory, "Passkey storage",
                        "New passkeys: ${storageMode.label.replaceFirstChar { it.lowercase() }}", enabled = true, onClick = onStorage)
                    // The secure element only holds P-256 keys, so the priority has nothing to choose there.
                    Item(wood, R.drawable.ic_swap_vert, "Algorithm priority",
                        when (storageMode) {
                            StorageMode.Vault -> "New passkeys prefer $firstAlgorithm"
                            StorageMode.Ask -> "Vault passkeys prefer $firstAlgorithm"
                            StorageMode.SecureElement -> "Secure element passkeys always use P-256"
                        },
                        enabled = storageMode != StorageMode.SecureElement, onClick = onAlgorithms)
                }

                Section("About", wood, seed = 33.1f) {
                    Item(wood, R.drawable.ic_info, "Credits",
                        "Open source libraries and data PasskeyChest uses", enabled = true, onClick = onCredits)
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** A titled group of settings; with the wooden look, the group sits on its own plank. */
@Composable
internal fun Section(title: String, wood: WoodPalette?, seed: Float, first: Boolean = false, content: @Composable () -> Unit) {
    // The first title starts where the first plank does on the home screen, 8 dp under the bar.
    Text(
        title,
        style = wood?.style(MaterialTheme.typography.titleSmall)
            ?: MaterialTheme.typography.titleSmall.copy(color = MaterialTheme.colorScheme.primary),
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = if (first) 8.dp else 24.dp, bottom = 8.dp).woodTextRelief(wood),
    )
    // Material 3 Expressive grouped list: each setting is its own tile (see Item), 2 dp apart; the
    // group's clip rounds the outer corners of the first and last tile.
    if (wood == null) Column(
        Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(20.dp)),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) { content() }
    else Plank(seed, wood, Modifier.padding(horizontal = 10.dp)) {
        Column(Modifier.padding(vertical = 6.dp)) { content() }
    }
}

@Composable
internal fun Item(
    wood: WoodPalette?,
    icon: Int,
    title: String,
    summary: String,
    enabled: Boolean,
    onClick: () -> Unit,
    role: Role = Role.Button,
    trailing: (@Composable () -> Unit)? = null,
) {
    val alpha = if (enabled) 1f else 0.38f
    val secondary = wood?.textSecondary ?: MaterialTheme.colorScheme.onSurfaceVariant
    // Settings rows sit on planks: pyrographed text there.
    val titleStyle = wood?.onPlank()?.style(MaterialTheme.typography.bodyLarge, alpha = alpha)
        ?: MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
    val summaryStyle = wood?.onPlank()?.style(MaterialTheme.typography.bodyMedium, secondary = true, alpha = alpha)
        ?: MaterialTheme.typography.bodyMedium.copy(color = secondary.copy(alpha = alpha))
    if (wood == null) {
        Surface(shape = RoundedCornerShape(4.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
            ItemContent(wood, icon, title, summary, enabled, onClick, role, trailing, alpha, secondary, titleStyle, summaryStyle)
        }
    } else ItemContent(wood, icon, title, summary, enabled, onClick, role, trailing, alpha, secondary, titleStyle, summaryStyle)
}

@Composable
private fun ItemContent(
    wood: WoodPalette?, icon: Int, title: String, summary: String, enabled: Boolean, onClick: () -> Unit,
    role: Role, trailing: (@Composable () -> Unit)?, alpha: Float, secondary: Color, titleStyle: TextStyle, summaryStyle: TextStyle,
) {
    ListItem(
        modifier = Modifier.clickable(enabled = enabled, role = role, onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        // Icons and switches centred on the text, also when the summary wraps to a second line.
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = {
            if (wood != null) WoodIcon(icon, null, wood, secondary = true, alpha = alpha)
            else Icon(painterResource(icon), contentDescription = null, tint = secondary.copy(alpha = alpha))
        },
        supportingContent = {
            Text(summary, style = summaryStyle, modifier = Modifier.woodTextRelief(wood?.onPlank()))
        },
        trailingContent = trailing,
    ) {
        Text(title, style = titleStyle, modifier = Modifier.woodTextRelief(wood?.onPlank()))
    }
}
