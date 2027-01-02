package app.passkeychest.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.passkeychest.IdleExit
import app.passkeychest.R
import app.passkeychest.crypto.AuthFailedException
import app.passkeychest.crypto.confirmUser
import app.passkeychest.crypto.isKeysNotReleased
import app.passkeychest.transfer.ExportActivity
import app.passkeychest.transfer.ExportChoice
import app.passkeychest.transfer.OtherApp
import app.passkeychest.transfer.TransferException
import app.passkeychest.vault.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Which passkeys [app] gets. Locked like the app itself: the list shows where the user has accounts. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExportScreen(activity: ExportActivity, app: OtherApp) {
    val wood = if (AppTheme.material) null else woodPalette()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var choices by remember { mutableStateOf<List<ExportChoice>?>(null) }
    var ticked by remember { mutableStateOf(emptySet<String>()) }
    var busy by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf<Int?>(null) }

    /** Runs [action] and returns what to tell the user if it fails. */
    suspend fun attempt(action: suspend () -> Unit): String? = try {
        action()
        null
    } catch (e: AuthFailedException) {
        if (e.cancelled) null else activity.getString(R.string.main_auth_failed, e.message)
    } catch (e: TransferException) {
        activity.getString(e.messageRes)
    } catch (e: Exception) {
        if (e.isKeysNotReleased()) activity.getString(R.string.main_keys_not_released_short)
        else activity.getString(R.string.main_error, e.message ?: e.javaClass.simpleName)
    }

    fun unlock() {
        scope.launch {
            val problem = attempt {
                activity.confirmUser(activity.getString(R.string.main_unlock_prompt))
                val all = withContext(Dispatchers.IO) { Vault.get(activity).passkeys() }.map(::ExportChoice)
                    // What can't be sent comes last.
                    .sortedWith(compareBy({ !it.possible }, { it.entry.rpId }, { (it.entry.label ?: it.entry.accountName).lowercase() }))
                ticked = all.filter { it.tickedAtFirst }.map { it.entry.idB64 }.toSet()
                choices = all
            }
            problem?.let { snackbar.showMessage(it) }
        }
    }

    fun send() {
        val ids = ticked
        scope.launch {
            busy = true
            IdleExit.acquire()
            val problem = try { attempt { activity.send(ids, app); sent = ids.size } } finally { busy = false; IdleExit.release() }
            problem?.let { snackbar.showMessage(it) }
        }
    }

    LaunchedEffect(Unit) { unlock() }
    val list = choices
    if (list == null) {
        Box(Modifier.fillMaxSize()) {
            LockedScreen(onUnlock = ::unlock, wood = wood)
            Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) { ChestSnackbarHost(snackbar, wooden = wood != null) }
        }
        return
    }

    // While the keys are being written, going back would leave the other app with half of them.
    BackHandler(enabled = busy) { }
    val possible = list.filter { it.possible }.map { it.entry.idB64 }.toSet()
    val note = MaterialTheme.typography.bodyLarge.copy(color = wood?.textSecondary ?: MaterialTheme.colorScheme.onSurfaceVariant)

    @Composable
    fun ChoiceRow(seed: Float, icon: Int, title: String, summary: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
        val item = @Composable {
            Item(wood, icon, title, summary, enabled = enabled, onClick = { onChange(!checked) }, role = Role.Checkbox, checked = checked) {
                if (wood != null) WoodSwitch(checked = checked, p = wood, enabled = enabled)
                else Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
            }
        }
        if (wood != null) Plank(seed, wood) { item() } else item()
    }

    Box(Modifier.fillMaxSize()) {
        if (wood != null) Box(Modifier.fillMaxSize().chestInterior(wood))
        Scaffold(
            containerColor = if (wood != null) Color.Transparent else MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = woodTopBarColors(wood),
                    title = { WoodTitle(stringResource(R.string.transfer_export_title), wood) },
                    navigationIcon = {
                        IconButton(enabled = !busy, onClick = activity::finish) { TopBarIcon(R.drawable.ic_close, stringResource(R.string.main_cancel), wood) }
                    },
                )
            },
            snackbarHost = { ChestSnackbarHost(snackbar, wooden = wood != null) },
            bottomBar = {
                if (ticked.isNotEmpty() && !busy) Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    val label = pluralStringResource(R.plurals.transfer_export_send, ticked.size, ticked.size)
                    if (wood != null) WoodButton(label, wood, ::send)
                    else FilledTonalButton(onClick = ::send, colors = deeperTonalColors()) { Text(label) }
                }
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(if (wood != null) 16.dp else 2.dp),
                ) {
                    item(key = "app") {
                        Column(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                app.icon?.let { Image(it.asImageBitmap(), contentDescription = null, modifier = Modifier.size(40.dp)) }
                                Column {
                                    Text(app.name, style = MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onBackground), modifier = Modifier.woodTextRelief(wood))
                                    if (app.name != app.packageName) Text(app.packageName, style = MaterialTheme.typography.bodyMedium.copy(color = note.color), modifier = Modifier.woodTextRelief(wood))
                                }
                            }
                            if (!app.isPasskeyApp) NoticeCard(stringResource(R.string.transfer_export_not_passkey_app))
                            Text(stringResource(if (list.isEmpty()) R.string.transfer_export_empty else R.string.transfer_export_intro, app.name), style = note, modifier = Modifier.woodTextRelief(wood))
                        }
                    }
                    if (possible.size > 1) item(key = "all") {
                        ChoiceRow(
                            3.3f, R.drawable.ic_check, stringResource(R.string.transfer_export_all),
                            pluralStringResource(R.plurals.transfer_export_selected, ticked.size, ticked.size),
                            checked = ticked == possible, enabled = !busy,
                        ) { ticked = if (it) possible else emptySet() }
                    }
                    items(list, key = { it.entry.idB64 }) { c ->
                        val p = c.entry
                        val notes = c.notes.map { it.text(c) }
                        ChoiceRow(
                            p.idB64.hashCode() % 997 / 10f, R.drawable.ic_key, p.rpId, (listOf(p.label ?: p.accountName) + notes).joinToString("\n"),
                            checked = p.idB64 in ticked, enabled = c.possible && !busy,
                        ) { on -> ticked = if (on) ticked + p.idB64 else ticked - p.idB64 }
                    }
                }
            }
        }
    }

    sent?.let { n ->
        ChestDialog(
            wood = wood,
            onDismissRequest = activity::finish,
            title = { Text(pluralStringResource(R.plurals.transfer_sent_title, n, n)) },
            text = { Text(stringResource(R.string.transfer_sent, app.name)) },
            confirmButton = { TextButton(onClick = activity::finish) { Text(stringResource(R.string.transfer_done)) } },
        )
    }
}

@Composable
private fun ExportChoice.Note.text(choice: ExportChoice): String = when (this) {
    ExportChoice.Note.SecureElement -> stringResource(R.string.transfer_note_secure_element)
    ExportChoice.Note.Rejected -> stringResource(R.string.transfer_note_rejected)
    ExportChoice.Note.NotBackupEligible -> stringResource(R.string.transfer_note_not_eligible)
    ExportChoice.Note.UncommonAlgorithm -> stringResource(R.string.transfer_note_algorithm, choice.entry.alg.label)
    ExportChoice.Note.UsedForEncryption -> stringResource(R.string.transfer_note_encryption)
}
