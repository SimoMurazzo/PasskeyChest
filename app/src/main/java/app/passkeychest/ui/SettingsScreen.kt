package app.passkeychest.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.passkeychest.R

/** The settings page that replaced the overflow menu. Dialogs stay owned by [App]. */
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
) {
    BackHandler(onBack = onBack)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

            Header("Backup")
            Item(R.drawable.ic_upload, "Export backup",
                if (hasBackupPassword) "Encrypted with your backup passphrase"
                else "You'll get a new passphrase to write down first",
                enabled = !busy, onClick = onExport)
            Item(R.drawable.ic_download, "Import backup", "Adds passkeys from a backup file",
                enabled = !busy, onClick = onImport)
            if (hasBackupPassword) {
                Item(R.drawable.ic_autorenew, "Rotate backup passphrase", "Future backups use a new passphrase",
                    enabled = !busy, onClick = onRotate)
            }

            Header("Appearance")
            Item(R.drawable.ic_image, "Fetch site icons",
                "When you create a passkey, download the site's icon from the site itself",
                enabled = !busy, onClick = onToggleIcons, role = Role.Switch) {
                Switch(checked = fetchIcons, onCheckedChange = null, enabled = !busy)
            }

            Header("System")
            Item(R.drawable.ic_tune, "Passkey provider settings",
                if (providerEnabled) "PasskeyChest is enabled" else "PasskeyChest isn't enabled yet",
                enabled = true, onClick = onProviderSettings)
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun Item(
    icon: Int,
    title: String,
    summary: String,
    enabled: Boolean,
    onClick: () -> Unit,
    role: Role = Role.Button,
    trailing: (@Composable () -> Unit)? = null,
) {
    val alpha = if (enabled) 1f else 0.38f
    ListItem(
        modifier = Modifier.clickable(enabled = enabled, role = role, onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha)) },
        supportingContent = { Text(summary, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha)) },
        trailingContent = trailing,
    ) {
        Text(title, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
    }
}
