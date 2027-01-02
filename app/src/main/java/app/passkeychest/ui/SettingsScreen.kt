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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
    /** When a site last sent an update about a passkey here (see Vault.lastSignalAt). */
    lastSignalAt: Long?,
    /** False without Play Services, through which updates from sites come. */
    signalsPossible: Boolean,
    /** Whether a notification is shown when an update changes a passkey (see SignalNotifications.enabled). */
    signalNotifications: Boolean,
    onBack: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    /** False without Play Services, which arranges transfers between apps. */
    transferPossible: Boolean,
    onImportFromApp: () -> Unit,
    /** Whether other apps may ask for passkeys (see ExportOffer). */
    exportAllowed: Boolean,
    onToggleExport: () -> Unit,
    onRotate: () -> Unit,
    onToggleIcons: () -> Unit,
    onProviderSettings: () -> Unit,
    onSignals: () -> Unit,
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
                    title = { WoodTitle(stringResource(R.string.settings_title), wood) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            TopBarIcon(R.drawable.ic_arrow_back, stringResource(R.string.settings_back), wood)
                        }
                    },
                )
            },
            snackbarHost = { ChestSnackbarHost(snackbar, wooden = wood != null) },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

                Section(stringResource(R.string.settings_section_backup), wood, seed = 11.3f, first = true) {
                    Item(wood, R.drawable.ic_upload, stringResource(R.string.settings_export_backup),
                        if (hasBackupPassword) stringResource(R.string.settings_export_backup_summary_encrypted)
                        else stringResource(R.string.settings_export_backup_summary_new),
                        enabled = !busy, onClick = onExport)
                    Item(wood, R.drawable.ic_download, stringResource(R.string.settings_import_backup), stringResource(R.string.settings_import_backup_summary),
                        enabled = !busy, onClick = onImport)
                    val needed = stringResource(R.string.transfer_needs_play_services)
                    Item(wood, R.drawable.ic_download, stringResource(R.string.transfer_import),
                        if (transferPossible) stringResource(R.string.transfer_import_summary) else needed,
                        enabled = !busy && transferPossible, onClick = onImportFromApp)
                    // Can always be turned off, also after Play Services was removed.
                    val exportEnabled = !busy && (transferPossible || exportAllowed)
                    Item(wood, R.drawable.ic_upload, stringResource(R.string.transfer_export),
                        if (transferPossible) stringResource(R.string.transfer_export_summary) else needed,
                        enabled = exportEnabled, onClick = onToggleExport, role = Role.Switch, checked = exportAllowed) {
                        if (wood != null) WoodSwitch(checked = exportAllowed, p = wood, enabled = exportEnabled)
                        else Switch(checked = exportAllowed, onCheckedChange = null, enabled = exportEnabled)
                    }
                    if (hasBackupPassword) {
                        Item(wood, R.drawable.ic_autorenew, stringResource(R.string.settings_rotate_passphrase), stringResource(R.string.settings_rotate_passphrase_summary),
                            enabled = !busy, onClick = onRotate)
                    }
                }

                Section(stringResource(R.string.settings_section_appearance), wood, seed = 27.9f) {
                    Item(wood, R.drawable.ic_palette, stringResource(R.string.settings_material_theme),
                        stringResource(R.string.settings_material_theme_summary),
                        enabled = true, onClick = onToggleMaterial, role = Role.Switch) {
                        if (wood != null) WoodSwitch(checked = false, p = wood)
                        else Switch(checked = true, onCheckedChange = null)
                    }
                    Item(wood, R.drawable.ic_image, stringResource(R.string.settings_fetch_icons),
                        stringResource(R.string.settings_fetch_icons_summary),
                        enabled = !busy, onClick = onToggleIcons, role = Role.Switch) {
                        if (wood != null) WoodSwitch(checked = fetchIcons, p = wood, enabled = !busy)
                        else Switch(checked = fetchIcons, onCheckedChange = null, enabled = !busy)
                    }
                }

                Section(stringResource(R.string.settings_section_system), wood, seed = 41.6f) {
                    Item(wood, R.drawable.ic_tune, stringResource(R.string.settings_provider_settings),
                        if (providerEnabled) stringResource(R.string.settings_provider_enabled)
                        else stringResource(R.string.settings_provider_disabled),
                        enabled = true, onClick = onProviderSettings)
                    Item(wood, R.drawable.ic_history, stringResource(R.string.settings_signals),
                        (lastSignalAt?.let { stringResource(R.string.settings_signals_last, daysAgo(LocalResources.current, it)) }
                            ?: stringResource(if (signalsPossible) R.string.settings_signals_none else R.string.settings_signals_unavailable))
                            .let { if (signalsPossible && !signalNotifications) stringResource(R.string.settings_signals_notifications_off, it) else it },
                        // Without Play Services none can arrive, so there is nothing to list either.
                        enabled = signalsPossible, onClick = onSignals)
                }

                Section(stringResource(R.string.settings_section_advanced), wood, seed = 5.7f) {
                    Item(wood, R.drawable.ic_memory, stringResource(R.string.settings_passkey_storage),
                        stringResource(R.string.settings_passkey_storage_summary, storageMode.label.replaceFirstChar { it.lowercase() }), enabled = true, onClick = onStorage)
                    // The secure element only holds P-256 keys, so the priority has nothing to choose there.
                    Item(wood, R.drawable.ic_swap_vert, stringResource(R.string.settings_algorithm_priority),
                        when (storageMode) {
                            StorageMode.Vault -> stringResource(R.string.settings_algorithm_priority_summary, firstAlgorithm)
                            StorageMode.Ask -> stringResource(R.string.settings_algorithm_priority_summary_ask, firstAlgorithm)
                            StorageMode.SecureElement -> stringResource(R.string.settings_algorithm_priority_summary_secure_element)
                        },
                        enabled = storageMode != StorageMode.SecureElement, onClick = onAlgorithms)
                }

                Section(stringResource(R.string.settings_section_about), wood, seed = 33.1f) {
                    val context = LocalContext.current
                    val uriHandler = LocalUriHandler.current
                    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
                    // runCatching: a phone without a browser has nothing to open the link with.
                    Item(wood, R.drawable.ic_code, stringResource(R.string.settings_version, version),
                        SOURCE_URL.removePrefix("https://"), enabled = true, onClick = { runCatching { uriHandler.openUri(SOURCE_URL) } })
                    Item(wood, R.drawable.ic_info, stringResource(R.string.settings_credits),
                        stringResource(R.string.settings_credits_summary), enabled = true, onClick = onCredits)
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** Where PasskeyChest's source code and releases are published. */
private const val SOURCE_URL = "https://github.com/SimoMurazzo/PasskeyChest"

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
    /** Null for a row that only informs. */
    onClick: (() -> Unit)?,
    role: Role = Role.Button,
    /** For a switch or checkbox: its state, which screen readers then announce. */
    checked: Boolean? = null,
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
            ItemContent(wood, icon, title, summary, enabled, onClick, role, checked, trailing, alpha, secondary, titleStyle, summaryStyle)
        }
    } else ItemContent(wood, icon, title, summary, enabled, onClick, role, checked, trailing, alpha, secondary, titleStyle, summaryStyle)
}

@Composable
private fun ItemContent(
    wood: WoodPalette?, icon: Int, title: String, summary: String, enabled: Boolean, onClick: (() -> Unit)?,
    role: Role, checked: Boolean?, trailing: (@Composable () -> Unit)?, alpha: Float, secondary: Color, titleStyle: TextStyle, summaryStyle: TextStyle,
) {
    ListItem(
        modifier = when {
            onClick == null -> Modifier
            checked != null -> Modifier.toggleable(checked, enabled = enabled, role = role, onValueChange = { onClick() })
            else -> Modifier.clickable(enabled = enabled, role = role, onClick = onClick)
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        // Icons and switches centred on the text, also when the summary wraps to a second line.
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = {
            if (wood != null) WoodIcon(icon, null, wood, secondary = true, alpha = alpha)
            else Icon(painterResource(icon), contentDescription = null, tint = secondary.copy(alpha = alpha), modifier = Modifier.size(24.dp * pictureScale()))
        },
        supportingContent = {
            Text(summary, style = summaryStyle, modifier = Modifier.woodTextRelief(wood?.onPlank()))
        },
        trailingContent = trailing,
    ) {
        Text(title, style = titleStyle, modifier = Modifier.woodTextRelief(wood?.onPlank()))
    }
}
