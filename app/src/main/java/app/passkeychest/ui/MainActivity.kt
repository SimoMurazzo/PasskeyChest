package app.passkeychest.ui

import android.content.ComponentName
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import android.content.Intent
import android.os.Bundle
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.provider.Settings
import android.Manifest
import android.app.NotificationManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.material3.ButtonColors
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.annotation.DrawableRes
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.Surface
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import android.content.res.Resources
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ContentTransform
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.passkeychest.IdleExit
import app.passkeychest.transfer.CxfReader
import app.passkeychest.transfer.ExportOffer
import app.passkeychest.transfer.IncomingTransfer
import app.passkeychest.transfer.JsonScanException
import app.passkeychest.transfer.OtherApp
import app.passkeychest.transfer.PlayServicesTransfer
import app.passkeychest.transfer.ReceivedPasskeys
import app.passkeychest.transfer.TransferException
import androidx.activity.result.IntentSenderRequest
import android.app.Activity
import app.passkeychest.R
import app.passkeychest.crypto.AlgorithmPriority
import app.passkeychest.backup.BackupCodec
import app.passkeychest.backup.BackupFormatException
import app.passkeychest.backup.Diceware
import app.passkeychest.backup.exportAll
import app.passkeychest.backup.importAll
import app.passkeychest.backup.normalizePassphrase
import app.passkeychest.crypto.AuthFailedException
import app.passkeychest.crypto.HardwareKeys
import app.passkeychest.crypto.StorageMode
import app.passkeychest.crypto.authorize
import app.passkeychest.crypto.confirmUser
import app.passkeychest.crypto.isKeysNotReleased
import app.passkeychest.hybrid.Hybrid
import app.passkeychest.provider.ChestProviderService
import app.passkeychest.provider.SignalNotifications
import app.passkeychest.vault.SignalEvent
import app.passkeychest.provider.SiteIcons
import app.passkeychest.util.B64
import app.passkeychest.vault.PasskeyEntry
import app.passkeychest.vault.SecretSession
import app.passkeychest.vault.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.UnrecoverableKeyException
import java.text.DateFormat
import java.util.Date
import javax.crypto.AEADBadTagException

/**
 * UI lock: the app's screen needs biometric/PIN every time it comes back to the foreground.
 * Process-wide so rotating the screen doesn't ask again. This only hides the UI; the keys keep
 * their own per-use authentication.
 */
/** What a notification asked the app to open, once it is unlocked. */
object OpenRequest {
    /** The page of recent updates from sites. */
    var signals by mutableStateOf(false)
}

object AppLock {
    var unlocked by mutableStateOf(false)
    /** Set while the app sends the user to its own file picker or settings, which must not relock it. */
    var awayOnPurpose = false
}

class MainActivity : ComponentActivity() {
    companion object {
        /**
         * The action of a notification about an update from a site. An action of its own, so that
         * Android hands the intent over instead of only bringing the open app to the front.
         */
        const val ACTION_SHOW_SIGNALS = "app.passkeychest.action.SHOW_SIGNALS"
    }

    /** Whether this screen is keeping the process alive (see [IdleExit]). */
    private var holdsProcess = false

    override fun onStart() {
        super.onStart()
        if (!holdsProcess) { IdleExit.acquire(); holdsProcess = true }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !AppLock.awayOnPurpose && !IncomingTransfer.underWay) {
            AppLock.unlocked = false
            releaseProcess()
        }
    }

    override fun onDestroy() {
        releaseProcess()
        super.onDestroy()
    }

    private fun releaseProcess() {
        if (holdsProcess) { holdsProcess = false; IdleExit.release() }
    }

    override fun onResume() {
        super.onResume()
        AppLock.awayOnPurpose = false
    }

    /** Call right before launching our own file picker or settings screen. */
    fun leavingOnPurpose() { AppLock.awayOnPurpose = true }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        followOpenRequest(intent)
    }

    /** A notification about an update from a site opens the page that lists them; reopening from Recents doesn't. */
    private fun followOpenRequest(intent: Intent) {
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0 && intent.action == ACTION_SHOW_SIGNALS) OpenRequest.signals = true
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        followAppLanguage(newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Keep the passkey list out of the recent-apps thumbnail (screenshots stay allowed,
        // unlike FLAG_SECURE): Recents shows a blank card instead of the last unlocked screen.
        setRecentsScreenshotEnabled(false)
        AppTheme.load(this)
        SortOrder.load(this)
        if (savedInstanceState == null) followOpenRequest(intent)
        setContent {
            ChestTheme {
                ChestOpening(
                    unlocked = AppLock.unlocked,
                    lid = { part -> LockedScreen(onUnlock = {}, wood = if (AppTheme.material) null else woodPalette(), part = part) },
                ) { App(this) }
            }
        }
    }

    /** Whether the user has enabled PasskeyChest as a credential provider in system settings. */
    fun isProviderEnabled(): Boolean = runCatching {
        getSystemService(android.credentials.CredentialManager::class.java)
            .isEnabledCredentialProviderService(ComponentName(this, ChestProviderService::class.java))
    }.getOrDefault(false)

    /** The notification settings for updates from sites; the app's, while its notifications are off. */
    fun openSignalNotificationSettings() {
        leavingOnPurpose()
        SignalNotifications.ensureChannel(this)
        val intent = if (getSystemService(NotificationManager::class.java).areNotificationsEnabled())
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_CHANNEL_ID, SignalNotifications.CHANNEL)
        else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        startActivity(intent.putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }

    fun openProviderSettings() {
        leavingOnPurpose()
        runCatching { CredentialManager.create(this).createSettingsPendingIntent().send() }
            .onFailure { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    /**
     * Opens the screen for choosing a PIN, pattern or password; where a phone doesn't offer it
     * directly, its security settings, or else the Settings app.
     */
    fun openScreenLockSettings() {
        leavingOnPurpose()
        for (action in listOf(DevicePolicyManager.ACTION_SET_NEW_PASSWORD, Settings.ACTION_SECURITY_SETTINGS, Settings.ACTION_SETTINGS)) {
            if (runCatching { startActivity(Intent(action)) }.isSuccess) return
        }
    }
}

/** How long the new backup passphrase keeps the screen on, after which the phone's own timeout applies. */
private const val PASSPHRASE_SCREEN_ON_MS = 5 * 60_000L

private sealed interface Dialog {
    data object None : Dialog
    /** Step 1 of setting a backup passphrase: show it. [forExport] continues into an export. */
    data class ShowPassphrase(val passphrase: String, val forExport: Boolean) : Dialog
    /** Step 2: the user types it back to prove it was written down. */
    data class ConfirmPassphrase(val passphrase: String, val forExport: Boolean) : Dialog
    data class ImportPassphrase(val file: ByteArray) : Dialog
    /** Before an import from another app: what that app may send. */
    data object TransferIntro : Dialog
    /** What another app sent, before it is stored. */
    class TransferReview(val received: ReceivedPasskeys, val from: OtherApp?) : Dialog
    data class Details(val entry: PasskeyEntry) : Dialog
    data class ConfirmDelete(val entry: PasskeyEntry) : Dialog
    data object ConfirmErase : Dialog
    /** Before an export that leaves passkeys out, or has nothing to write: what the backup will hold. */
    data class ExportCoverage(val included: Int, val skipped: Int) : Dialog
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun App(activity: MainActivity) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val diceware = remember { Diceware(resources.openRawResource(R.raw.diceware_wordlist)) }

    var readiness by remember { mutableStateOf(HardwareKeys.readiness(context)) }
    var passkeys by remember { mutableStateOf<List<PasskeyEntry>>(emptyList()) }
    var hasBackupPassword by remember { mutableStateOf(false) }
    var fetchIcons by remember { mutableStateOf(false) }
    var lastSignalAt by remember { mutableStateOf<Long?>(null) }
    var signalLog by remember { mutableStateOf<List<SignalEvent>>(emptyList()) }
    var lockWarningDismissed by remember { mutableStateOf(LockWarning.dismissed(context)) }
    var askNotifications by remember { mutableStateOf(NotificationPermission.shouldAsk(context)) }
    val woodTheme = !AppTheme.material
    val wood = woodPalette()
    var siteIcons by remember { mutableStateOf<Map<String, ImageBitmap>>(emptyMap()) }
    var loadError by remember { mutableStateOf<String?>(null) }
    // The Keystore says the vault's keys are gone for good, as opposed to a failure that may pass.
    var loadErrorPermanent by remember { mutableStateOf(false) }
    // The phone hasn't released the keys since its last unlock: nothing is lost (see isKeysNotReleased).
    var loadErrorNotReleased by remember { mutableStateOf(false) }
    var providerEnabled by remember { mutableStateOf(true) }
    var dialog by remember { mutableStateOf<Dialog>(Dialog.None) }
    var busy by remember { mutableStateOf<String?>(null) }
    // A newly confirmed passphrase waiting for the first export to succeed before being stored.
    var pendingPassphrase by remember { mutableStateOf<String?>(null) }

    suspend fun refresh() {
        readiness = HardwareKeys.readiness(context)
        if (readiness != HardwareKeys.Readiness.Ready) return
        if (!AppLock.unlocked) {
            passkeys = emptyList()
            siteIcons = emptyMap()
            return
        }
        providerEnabled = activity.isProviderEnabled()
        runCatching {
            withContext(Dispatchers.IO) {
                val v = Vault.get(context)
                // Icons are decoration: a failure with them must not look like a vault that can't be opened.
                val icons = runCatching {
                    v.icons().mapNotNull { (rp, png) ->
                        BitmapFactory.decodeByteArray(png, 0, png.size)?.let { rp to it.asImageBitmap() }
                    }.toMap()
                }.getOrDefault(emptyMap())
                Loaded(
                    v.passkeys().sortedWith(compareBy({ it.rpId }, { (it.label ?: it.accountName).lowercase() })),
                    v.hasBackupPassword(), v.fetchIconsEnabled(), icons, v.lastSignalAt(), v.signalLog(),
                )
            }
        }.onSuccess {
            passkeys = it.passkeys; hasBackupPassword = it.hasBackupPassword
            fetchIcons = it.fetchIcons; siteIcons = it.icons; lastSignalAt = it.lastSignalAt; signalLog = it.signalLog; loadError = null
        }.onFailure {
            loadError = it.message ?: it.toString()
            loadErrorPermanent = generateSequence(it) { e -> e.cause }
                .any { e -> e is KeyPermanentlyInvalidatedException || e is UnrecoverableKeyException }
            loadErrorNotReleased = it.isKeysNotReleased()
        }
    }

    fun run(label: String, action: suspend () -> String?) {
        scope.launch {
            busy = label
            // Leaving the app must not end the process in the middle of an export or import.
            IdleExit.acquire()
            val message = try {
                action()
            } catch (e: AuthFailedException) {
                if (e.cancelled) null else context.getString(R.string.main_auth_failed, e.message)
            } catch (e: AEADBadTagException) {
                context.getString(R.string.main_wrong_passphrase)
            } catch (e: TransferException) {
                context.getString(e.messageRes)
            } catch (e: BackupFormatException) {
                context.getString(R.string.main_error, context.getString(e.messageRes))
            } catch (e: Exception) {
                if (e.isKeysNotReleased()) context.getString(R.string.main_keys_not_released_short)
                else context.getString(R.string.main_error, e.message ?: e.javaClass.simpleName)
            } finally {
                busy = null
                IdleExit.release()
            }
            refresh()
            message?.let { snackbar.showMessage(it) }
        }
    }

    // First launch: the disclaimer comes before anything else, including the unlock prompt.
    var disclaimerAccepted by remember { mutableStateOf(Disclaimer.accepted(context)) }

    // Ask once per return to the foreground; after a cancel, wait for the Unlock button.
    var autoPrompted by remember { mutableStateOf(false) }
    fun unlock() {
        scope.launch {
            try {
                activity.confirmUser(context.getString(R.string.main_unlock_prompt))
                AppLock.unlocked = true
            } catch (_: AuthFailedException) {
                // stay locked
            }
            refresh()
        }
    }
    // Leaving the foreground re-arms the automatic prompt for the next return.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { autoPrompted = false }
    // Re-read on every return, which includes coming back from the notification settings.
    var notificationsOn by remember { mutableStateOf(SignalNotifications.enabled(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notificationsOn = SignalNotifications.enabled(context)
        scope.launch { refresh() }
        if (disclaimerAccepted && !AppLock.unlocked && !autoPrompted && HardwareKeys.readiness(context) == HardwareKeys.Readiness.Ready) {
            autoPrompted = true
            unlock()
        }
    }
    LaunchedEffect(Unit) { refresh() }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) SignalNotifications.ensureChannel(context)
        notificationsOn = SignalNotifications.enabled(context)
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val newPassphrase = pendingPassphrase
        pendingPassphrase = null
        if (uri == null) return@rememberLauncherForActivityResult
        run(context.getString(R.string.main_exporting)) {
            val (ids, data) = activity.withSecrets(
                context.getString(R.string.main_export_prompt_title), context.getString(R.string.main_export_prompt_subtitle),
            ) { vault, session ->
                newPassphrase?.let { vault.setBackupPassword(session, it) }
                val passphrase = checkNotNull(vault.backupPassword(session)) { context.getString(R.string.main_no_backup_passphrase) }
                val items = vault.exportAll(session)
                try {
                    items.map { B64.encode(it.credentialId) } to BackupCodec.encrypt(items, passphrase)
                } finally {
                    items.forEach { it.privateKey.fill(0); it.prfKey.fill(0) }
                }
            }
            // Import refuses anything larger, so don't write a backup that can't be restored.
            check(data.size <= BackupCodec.MAX_FILE_BYTES) { context.getString(R.string.main_backup_too_large) }
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(data) }
                // Only once the file is written: from now on sign-ins report these as backed up (BS).
                Vault.get(context).markBackedUp(ids)
            }
            val count = ids.size
            // Their keys can't leave the secure element, so they are in no backup.
            val skipped = passkeys.count { it.hardware }
            context.resources.getQuantityString(R.plurals.main_exported, count, count) +
                if (skipped > 0) context.resources.getQuantityString(R.plurals.main_exported_skipped, skipped, skipped) else ""
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = runCatching {
                withContext(Dispatchers.IO) {
                    // One byte past the limit is enough to tell that the file is too large.
                    context.contentResolver.openInputStream(uri)!!.use { it.readNBytes(BackupCodec.MAX_FILE_BYTES + 1) }
                }
            }.getOrNull()
            if (bytes == null || bytes.size > BackupCodec.MAX_FILE_BYTES) snackbar.showMessage(context.getString(R.string.main_cannot_read_file))
            else dialog = Dialog.ImportPassphrase(bytes)
        }
    }

    val transferLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) {
            IncomingTransfer.cancel(context)
            return@rememberLauncherForActivityResult
        }
        run(context.getString(R.string.main_importing)) {
            val data = IncomingTransfer.finish(context)
            val received = try {
                withContext(Dispatchers.Default) { CxfReader.read(data) }
            } catch (e: JsonScanException) {
                throw TransferException(R.string.transfer_unreadable, e)
            } finally {
                data.fill(0)
            }
            dialog = Dialog.TransferReview(received, withContext(Dispatchers.IO) { OtherApp.of(context, result.data) })
            null
        }
    }

    fun importFromApp() = run(context.getString(R.string.transfer_connecting)) {
        try {
            val screen = PlayServicesTransfer.importScreen(context, IncomingTransfer.begin(context))
            transferLauncher.launch(IntentSenderRequest.Builder(screen.intentSender).build())
        } catch (t: Throwable) {
            IncomingTransfer.cancel(context)
            throw t
        }
        null
    }

    var exportAllowed by remember { mutableStateOf(ExportOffer.allowed(context)) }
    LaunchedEffect(Unit) { ExportOffer.renew(context) }
    fun toggleExport() = run(context.getString(R.string.transfer_connecting)) {
        try {
            if (exportAllowed) ExportOffer.disallow(context) else ExportOffer.allow(context)
        } finally {
            exportAllowed = ExportOffer.allowed(context)
        }
        null
    }

    fun exportFileName() = "passkeychest-backup-${java.time.LocalDate.now()}.json"

    fun startExport() {
        if (hasBackupPassword) { activity.leavingOnPurpose(); exportLauncher.launch(exportFileName()) }
        else dialog = Dialog.ShowPassphrase(diceware.generate(), forExport = true)
    }

    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showAlgorithms by rememberSaveable { mutableStateOf(false) }
    var showCredits by rememberSaveable { mutableStateOf(false) }
    var showStorage by rememberSaveable { mutableStateOf(false) }
    var showSignals by rememberSaveable { mutableStateOf(false) }
    // From a notification: straight to the page, with Settings behind it for the way back.
    LaunchedEffect(OpenRequest.signals, AppLock.unlocked) {
        if (OpenRequest.signals && AppLock.unlocked) {
            showSettings = true; showSignals = true
            OpenRequest.signals = false
        }
    }
    var showScanner by rememberSaveable { mutableStateOf(false) }
    // The search box replaces the title while it is open; closing it clears the search.
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    fun closeSearch() { searching = false; query = "" }
    // Using passkeys on a computer needs Play Services to run the QR protocol; without it, no button.
    val hybridAvailable = remember { Hybrid.available(context) }
    val ready = readiness == HardwareKeys.Readiness.Ready

    // A missing screen lock is setup still to do, not an error: it gets the app's normal look.
    val needsScreenLock = readiness == HardwareKeys.Readiness.NoSecureLockScreen
    val woodScreen = woodTheme && (ready || needsScreenLock)

    val gate = when {
        !disclaimerAccepted -> Gate.Disclaimer
        readiness == HardwareKeys.Readiness.Ready && !AppLock.unlocked -> Gate.Locked
        else -> Gate.Open
    }

    // Which screen is showing. AnimatedContent slides between them: a deeper screen comes in from
    // the right, going back slides it out to the right. Each branch below draws from the screen it
    // is given (not from the flags), so the outgoing screen stays intact while it slides away.
    val screen = when {
        showScanner && ready && hybridAvailable -> Screen.Scanner
        showSettings && showCredits && ready -> Screen.Credits
        showSettings && showAlgorithms && ready -> Screen.Algorithms
        showSettings && showStorage && ready -> Screen.Storage
        showSettings && showSignals && ready -> Screen.Signals
        showSettings && ready -> Screen.Settings
        else -> Screen.Home
    }
    // Leaving the notice slides forward into the app. Towards the lock screen it switches directly:
    // the PIN prompt opens at once and would hide a slide. Unlocking is animated by ChestOpening
    // around the whole app, and relocking is instant.
    AnimatedContent(
        targetState = gate,
        transitionSpec = {
            if (initialState == Gate.Disclaimer && targetState == Gate.Open) screenSlide(forward = true)
            else EnterTransition.None togetherWith ExitTransition.None
        },
        label = "gate",
    ) { g ->
    when (g) {
    Gate.Disclaimer -> DisclaimerScreen(wood = if (woodTheme) wood else null, onAccept = {
        Disclaimer.accept(context)
        disclaimerAccepted = true
        if (readiness == HardwareKeys.Readiness.Ready && !AppLock.unlocked) {
            autoPrompted = true
            unlock()
        }
    })
    Gate.Locked -> LockedScreen(onUnlock = ::unlock, wood = if (woodTheme) wood else null)
    Gate.Open -> AnimatedContent(
        targetState = screen,
        transitionSpec = { screenSlide(forward = targetState.depth > initialState.depth) },
        label = "screens",
    ) { shown ->
    if (shown == Screen.Scanner) QrScannerScreen(
        wood = if (woodTheme) wood else null,
        onBack = { showScanner = false },
        onLink = { link ->
            showScanner = false
            // Hand the code to Play Services (explicit package); it connects to the computer and
            // then offers PasskeyChest. The app relocks when it goes to the background.
            runCatching { activity.startActivity(Hybrid.handOffIntent(link)) }
                .onFailure { scope.launch { snackbar.showMessage(context.getString(R.string.main_hybrid_failed, it.message)) } }
        },
        onLeaveApp = activity::leavingOnPurpose,
    ) else if (shown == Screen.Credits) CreditsScreen(
        wood = if (woodTheme) wood else null,
        onBack = { showCredits = false },
    ) else if (shown == Screen.Algorithms) AlgorithmsScreen(
        wood = if (woodTheme) wood else null,
        onBack = { showAlgorithms = false },
    ) else if (shown == Screen.Storage) StorageScreen(
        wood = if (woodTheme) wood else null,
        onBack = { showStorage = false },
    ) else if (shown == Screen.Signals) SignalsScreen(
        wood = if (woodTheme) wood else null,
        events = signalLog,
        lastSignalAt = lastSignalAt,
        notificationsOn = notificationsOn,
        onNotifications = activity::openSignalNotificationSettings,
        onBack = { showSignals = false },
    ) else if (shown == Screen.Settings) SettingsScreen(
        snackbar = snackbar,
        busy = busy != null,
        hasBackupPassword = hasBackupPassword,
        fetchIcons = fetchIcons,
        providerEnabled = providerEnabled,
        lastSignalAt = lastSignalAt,
        signalsPossible = remember { Hybrid.playServicesInstalled(context) },
        signalNotifications = notificationsOn,
        onBack = { showSettings = false },
        onExport = export@{
            // With a vault that can't be opened there is no list to describe: say why instead.
            loadError?.let { err ->
                scope.launch {
                    snackbar.showMessage(if (loadErrorNotReleased) context.getString(R.string.main_keys_not_released_short)
                        else context.getString(R.string.main_error, err))
                }
                return@export
            }
            // Secure-element passkeys can't be exported: say what the backup will and won't hold
            // before anything is written, and write nothing when it would hold nothing.
            val skipped = passkeys.count { it.hardware }
            if (skipped > 0 || passkeys.isEmpty()) dialog = Dialog.ExportCoverage(passkeys.size - skipped, skipped)
            else startExport()
        },
        onImport = { activity.leavingOnPurpose(); importLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*")) },
        transferPossible = remember { Hybrid.playServicesInstalled(context) },
        onImportFromApp = { dialog = Dialog.TransferIntro },
        exportAllowed = exportAllowed,
        onToggleExport = ::toggleExport,
        onRotate = { dialog = Dialog.ShowPassphrase(diceware.generate(), forExport = false) },
        onToggleIcons = {
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { Vault.get(context).setFetchIcons(!fetchIcons) } }
                    .onFailure {
                        snackbar.showMessage(if (it.isKeysNotReleased()) context.getString(R.string.main_keys_not_released_short)
                            else context.getString(R.string.main_setting_failed, it.message))
                    }
                refresh()
            }
        },
        onProviderSettings = activity::openProviderSettings,
        onSignals = { showSignals = true },
        firstAlgorithm = remember(showAlgorithms) { AlgorithmPriority.load(context).first().label },
        onAlgorithms = { showAlgorithms = true },
        storageMode = remember(showStorage) { StorageMode.load(context) },
        onStorage = { showStorage = true },
        onCredits = { showCredits = true },
        wood = if (woodTheme) wood else null,
        onToggleMaterial = { AppTheme.setMaterial(context, !AppTheme.material) },
    ) else Box(Modifier.fillMaxSize()) {
    BackHandler(enabled = searching, onBack = ::closeSearch)
    // The last passkey deleted while searching: nothing left to search.
    LaunchedEffect(passkeys.isEmpty()) { if (passkeys.isEmpty()) closeSearch() }
    // Drawn as a separate, cached layer under the Scaffold, so scrolling doesn't redraw it.
    if (woodScreen) Box(Modifier.fillMaxSize().chestInterior(wood))
    Scaffold(
        containerColor = if (woodScreen) Color.Transparent else MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = woodTopBarColors(if (woodScreen) wood else null),
                title = {
                    if (searching) SearchField(query, { query = it }, if (woodScreen) wood else null)
                    else WoodTitle("PasskeyChest", if (woodScreen) wood else null)
                },
                actions = {
                    if (ready) {
                        if (searching) IconButton(onClick = ::closeSearch) {
                            TopBarIcon(R.drawable.ic_close, stringResource(R.string.main_close_search), if (woodScreen) wood else null)
                        } else if (passkeys.isNotEmpty()) IconButton(onClick = { searching = true }) {
                            TopBarIcon(R.drawable.ic_search, stringResource(R.string.main_search_passkeys), if (woodScreen) wood else null)
                        }
                        if (passkeys.isNotEmpty()) SortButton(if (woodScreen) wood else null)
                        IconButton(onClick = { showSettings = true }) {
                            TopBarIcon(R.drawable.ic_settings, stringResource(R.string.main_settings), if (woodScreen) wood else null)
                        }
                    }
                },
            )
        },
        snackbarHost = { ChestSnackbarHost(snackbar, wooden = woodScreen) },
        floatingActionButton = {
            // The standard slot is 16 dp above the navigation bar. With gesture navigation that bar is
            // a mostly empty strip, so the gap reads as too high: there the button sits 8 dp lower.
            // Gesture navigation is the case where the bottom strip has nothing tappable in it.
            val gestureNav = WindowInsets.tappableElement.getBottom(LocalDensity.current) == 0
            if (ready && hybridAvailable) Box(Modifier.offset(y = if (gestureNav) 8.dp else 0.dp)) {
                QrButton(if (woodScreen) wood else null) { showScanner = true }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (busy != null) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (!ready) {
                if (needsScreenLock) SetupCard(
                    stringResource(R.string.main_screen_lock), stringResource(R.string.main_no_screen_lock),
                    if (woodScreen) wood else null, onOpen = activity::openScreenLockSettings,
                )
                else Box(Modifier.padding(16.dp)) { RequirementCard(readiness) }
                return@Column
            }
            if (HardwareKeys.isInsecureDebugMode()) {
                // Starts 8 dp under the bar, where the first plank and the Backup section start.
                Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)) {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Text(
                            stringResource(R.string.main_debug_warning),
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
            loadError?.let { err ->
                Box(Modifier.padding(16.dp)) {
                    ErrorCard(
                        stringResource(when {
                            loadErrorNotReleased -> R.string.main_keys_not_released
                            loadErrorPermanent -> R.string.main_vault_keys_gone
                            else -> R.string.main_vault_error
                        }, err),
                        onRetry = { scope.launch { refresh() } },
                        // Erasing would destroy what is only temporarily out of reach.
                        onErase = if (loadErrorNotReleased) null else ({ dialog = Dialog.ConfirmErase }),
                    )
                }
            }
            if (!providerEnabled) SetupCard(
                stringResource(R.string.main_credential_provider), stringResource(R.string.main_credential_provider_text),
                if (woodScreen) wood else null, onOpen = activity::openProviderSettings,
            )
            // Why the app would like to send notifications, before the system asks; once either way.
            if (loadError == null && askNotifications) {
                val decide = { allow: Boolean ->
                    NotificationPermission.markAsked(context)
                    askNotifications = false
                    if (allow) {
                        activity.leavingOnPurpose()
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                SetupCard(
                    stringResource(R.string.main_notifications_title), stringResource(R.string.main_notifications_text),
                    if (woodScreen) wood else null, button = stringResource(R.string.main_notifications_continue),
                    secondary = stringResource(R.string.main_notifications_not_now) to { decide(false) },
                ) { decide(true) }
            }
            // Once there is a passkey to lose: removing the screen lock would destroy the vault's keys.
            if (loadError == null && passkeys.isNotEmpty() && !lockWarningDismissed) SetupCard(
                stringResource(R.string.main_keep_screen_lock), stringResource(R.string.main_keep_screen_lock_text),
                if (woodScreen) wood else null, button = stringResource(R.string.main_got_it), icon = R.drawable.ic_warning,
            ) {
                LockWarning.dismiss(context)
                lockWarningDismissed = true
            }
            if (passkeys.isEmpty()) {
                // With a vault that couldn't be opened, the card above says so: there is no list to describe.
                if (loadError == null) Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.main_no_passkeys),
                        style = if (woodScreen) wood.style(MaterialTheme.typography.bodyLarge, secondary = true)
                            else MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.woodTextRelief(if (woodScreen) wood else null),
                    )
                }
                return@Column
            }
            // Colours come from the site order, so they stay the same whatever the list is sorted or searched by.
            val hues = remember(passkeys) { assignSiteHues(passkeys.map { it.rpId }) }
            val shown = remember(passkeys, SortOrder.key, SortOrder.reversed, query) {
                SortOrder.apply(passkeys.filter { matchesSearch(it, query) }, SortOrder.key, SortOrder.reversed)
            }
            // A new order or search starts from its first passkey (the list would otherwise keep the old top one in view).
            val listState = rememberLazyListState()
            LaunchedEffect(SortOrder.key, SortOrder.reversed, query) { listState.scrollToItem(0) }
            if (shown.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.main_no_match, query.trim()),
                        style = if (woodScreen) wood.style(MaterialTheme.typography.bodyLarge, secondary = true)
                            else MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.woodTextRelief(if (woodScreen) wood else null),
                    )
                }
                return@Column
            }
            // Passkeys their site no longer accepts come last, under a heading of their own.
            val (rejected, offered) = shown.partition { it.hidden }
            if (woodScreen) LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = if (hybridAvailable) 96.dp else 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                fun planks(list: List<PasskeyEntry>, wood: WoodPalette) = items(list, key = { it.idB64 }) { p ->
                    PlankRow(p, hues.getValue(p.rpId), siteIcons[p.rpId], wood) { dialog = Dialog.Details(p) }
                }
                planks(offered, wood)
                if (rejected.isNotEmpty()) item(key = "rejected") { RejectedHeading(wood, first = offered.isEmpty()) }
                planks(rejected, wood.aged())
            } else LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = if (hybridAvailable) 96.dp else 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                // Material 3 Expressive grouped list: separate tiles, large outer corners, small inner ones.
                fun tiles(list: List<PasskeyEntry>) = itemsIndexed(list, key = { _, p -> p.idB64 }) { index, p ->
                    // A passkey its site rejected is an outlined tile instead of a filled one, as its plank is aged in the wooden look.
                    Surface(
                        shape = tileShape(first = index == 0, last = index == list.lastIndex),
                        color = if (p.hidden) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerHighest,
                        border = if (p.hidden) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                    ) {
                        PasskeyRow(p, hues.getValue(p.rpId), siteIcons[p.rpId]) { dialog = Dialog.Details(p) }
                    }
                }
                tiles(offered)
                if (rejected.isNotEmpty()) item(key = "rejected") { RejectedHeading(null, first = offered.isEmpty()) }
                tiles(rejected)
            }
        }
    }
    }
    }
    }
    }
    // Dialogs belong to the open app, never to the notice or the lock screen.
    if (gate != Gate.Open) return

    val dialogWood = if (woodTheme) wood else null
    when (val d = dialog) {
        Dialog.None -> Unit
        is Dialog.ShowPassphrase -> ChestDialog(
            wood = dialogWood,
            onDismissRequest = { dialog = Dialog.None },
            title = { Text(stringResource(if (d.forExport) R.string.main_your_passphrase else R.string.main_new_passphrase)) },
            text = {
                // The words are gone once the screen turns off (the process ends, see IdleExit), so
                // don't let it time out while they are being written down. Only for a while, so a
                // phone left on this dialog still turns its screen off eventually.
                val view = LocalView.current
                LaunchedEffect(view) {
                    view.keepScreenOn = true
                    try {
                        delay(PASSPHRASE_SCREEN_ON_MS)
                    } finally {
                        view.keepScreenOn = false
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.main_write_down))
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                        Text(
                            d.passphrase.split(" ").mapIndexed { i, w -> "${i + 1}. $w" }.joinToString("\n"),
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(16.dp).fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { dialog = Dialog.ConfirmPassphrase(d.passphrase, d.forExport) }) { Text(stringResource(R.string.main_wrote_it_down)) }
            },
            dismissButton = { TextButton(onClick = { dialog = Dialog.None }) { Text(stringResource(R.string.main_cancel)) } },
        )
        is Dialog.ConfirmPassphrase -> {
            var typed by remember(d) { mutableStateOf("") }
            val matches = normalizePassphrase(typed) == d.passphrase
            ChestDialog(
                wood = dialogWood,
                onDismissRequest = { dialog = Dialog.None },
                title = { Text(stringResource(R.string.main_confirm_passphrase)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.main_type_words))
                        PassphraseField(typed) { typed = it }
                    }
                },
                confirmButton = {
                    TextButton(enabled = matches, onClick = {
                        dialog = Dialog.None
                        if (d.forExport) {
                            pendingPassphrase = d.passphrase
                            activity.leavingOnPurpose()
                            exportLauncher.launch(exportFileName())
                        } else {
                            run(context.getString(R.string.main_saving_passphrase)) {
                                activity.withSecrets(context.getString(R.string.main_change_passphrase_prompt), null) { vault, session ->
                                    vault.setBackupPassword(session, d.passphrase)
                                }
                                context.getString(R.string.main_passphrase_changed)
                            }
                        }
                    }) { Text(stringResource(R.string.main_confirm)) }
                },
                dismissButton = {
                    TextButton(onClick = { dialog = Dialog.ShowPassphrase(d.passphrase, d.forExport) }) { Text(stringResource(R.string.main_show_again)) }
                },
            )
        }
        Dialog.TransferIntro -> TransferIntroDialog(dialogWood, onDismiss = { dialog = Dialog.None }, onContinue = { dialog = Dialog.None; importFromApp() })
        is Dialog.TransferReview -> TransferReviewDialog(
            dialogWood, d.received, d.from,
            onDismiss = { d.received.wipe(); dialog = Dialog.None },
            onImport = {
                dialog = Dialog.None
                val items = d.received.passkeys
                run(context.getString(R.string.main_importing)) {
                    try {
                        val r = activity.withSecrets(
                            context.getString(R.string.main_import_prompt_title),
                            context.resources.getQuantityString(R.plurals.transfer_import_prompt, items.size, items.size),
                        ) { vault, session -> vault.importAll(session, items, fromBackup = false) }
                        SiteIcons.fetchMissingInBackground(context, items.map { it.rpId }) { scope.launch { refresh() } }
                        val added = context.resources.getQuantityString(R.plurals.main_imported, r.imported, r.imported) +
                            if (r.skipped > 0) context.resources.getQuantityString(R.plurals.main_imported_skipped, r.skipped, r.skipped) else ""
                        if (r.imported > 0) context.getString(R.string.transfer_import_done, added) else added
                    } finally {
                        d.received.wipe()
                    }
                }
            },
        )
        is Dialog.ImportPassphrase -> {
            var typed by remember(d) { mutableStateOf("") }
            ChestDialog(
                wood = dialogWood,
                onDismissRequest = { dialog = Dialog.None },
                title = { Text(stringResource(R.string.main_import_backup)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.main_enter_passphrase))
                        PassphraseField(typed) { typed = it }
                    }
                },
                confirmButton = {
                    TextButton(enabled = typed.isNotBlank(), onClick = {
                        dialog = Dialog.None
                        val passphrase = typed
                        run(context.getString(R.string.main_importing)) {
                            val items = withContext(Dispatchers.Default) { BackupCodec.decrypt(d.file, passphrase) }
                            try {
                                val r = activity.withSecrets(
                                    context.getString(R.string.main_import_prompt_title),
                                    context.resources.getQuantityString(R.plurals.main_import_prompt_subtitle, items.size, items.size),
                                ) { vault, session ->
                                    vault.importAll(session, items)
                                }
                                // Icons aren't in backups: fetch them again if the setting is on.
                                SiteIcons.fetchMissingInBackground(context, items.map { it.rpId }) { scope.launch { refresh() } }
                                context.resources.getQuantityString(R.plurals.main_imported, r.imported, r.imported) +
                                    if (r.skipped > 0) context.resources.getQuantityString(R.plurals.main_imported_skipped, r.skipped, r.skipped) else ""
                            } finally {
                                items.forEach { it.privateKey.fill(0); it.prfKey.fill(0) }
                            }
                        }
                    }) { Text(stringResource(R.string.main_import)) }
                },
                dismissButton = { TextButton(onClick = { dialog = Dialog.None }) { Text(stringResource(R.string.main_cancel)) } },
            )
        }
        is Dialog.Details -> {
            val p = d.entry
            var name by remember(d) { mutableStateOf(p.label ?: "") }
            val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, java.util.Locale.forLanguageTag(stringResource(R.string.main_locale_tag)))
            ChestDialog(
                wood = dialogWood,
                onDismissRequest = { dialog = Dialog.None },
                title = { Text(p.rpId) },
                text = {
                    // Scrolls when it doesn't fit: a small screen, large text or an open keyboard.
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        p.rejectedAt?.let { since ->
                            Text(stringResource(if (p.hidden) R.string.main_rejected_text else R.string.main_rejected_kept_text, shortDate(resources, since)))
                            val saving = stringResource(R.string.main_saving)
                            val offeredAgain = stringResource(R.string.main_offered_again)
                            val offerAgain = {
                                if (busy == null) {
                                    dialog = Dialog.None
                                    run(saving) {
                                        withContext(Dispatchers.IO) { Vault.get(context).offerAgain(p.credentialId) }
                                        offeredAgain
                                    }
                                }
                            }
                            val label = stringResource(R.string.main_offer_again)
                            if (p.hidden) {
                                if (dialogWood != null) WoodButton(label, dialogWood, offerAgain)
                                else FilledTonalButton(onClick = offerAgain, enabled = busy == null) { Text(label) }
                            }
                        }
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it.take(Vault.MAX_LABEL) },
                            label = { Text(stringResource(R.string.main_name)) },
                            placeholder = { Text(p.accountName) },
                            singleLine = true,
                            colors = dialogFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            DetailLine(stringResource(R.string.main_account), listOf(p.userName, p.userDisplayName).filter { !it.isNullOrBlank() }.distinct().joinToString(" · "))
                            DetailLine(stringResource(R.string.main_algorithm), p.alg.label)
                            DetailLine(stringResource(R.string.main_kept_in), stringResource(when {
                                p.hardware -> R.string.main_kept_in_hardware
                                p.backedUp -> R.string.main_kept_in_vault_backed_up
                                else -> R.string.main_kept_in_vault
                            }))
                            DetailLine(stringResource(R.string.main_prf_used), stringResource(if (p.prfUsed) R.string.main_prf_used_yes else R.string.main_prf_used_no))
                            DetailLine(stringResource(R.string.main_created), date.format(Date(p.createdAt)))
                            val lastUsedLabel = stringResource(R.string.main_last_used)
                            p.lastUsedAt?.let { DetailLine(lastUsedLabel, date.format(Date(it))) }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        dialog = Dialog.None
                        run(context.getString(R.string.main_saving)) {
                            withContext(Dispatchers.IO) { Vault.get(context).rename(p.credentialId, name) }
                            null
                        }
                    }) { Text(stringResource(R.string.main_save)) }
                },
                dismissButton = {
                    TextButton(
                        enabled = busy == null,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        onClick = { dialog = Dialog.ConfirmDelete(p) },
                    ) { Text(stringResource(R.string.main_delete)) }
                },
            )
        }
        is Dialog.ConfirmDelete -> ChestDialog(
            wood = dialogWood,
            onDismissRequest = { dialog = Dialog.None },
            title = { Text(stringResource(R.string.main_delete_title)) },
            text = {
                val name = d.entry.label ?: d.entry.accountName
                Text(stringResource(if (d.entry.hardware) R.string.main_delete_text_hardware else R.string.main_delete_text, name, d.entry.rpId) +
                    if (d.entry.prfUsed) " " + stringResource(R.string.main_delete_text_prf) else "")
            },
            confirmButton = {
                TextButton(onClick = {
                    dialog = Dialog.None
                    run(context.getString(R.string.main_deleting)) {
                        activity.withSecrets(context.getString(R.string.main_delete_prompt), d.entry.rpId) { vault, _ -> vault.delete(d.entry.credentialId) }
                        context.getString(R.string.main_passkey_deleted)
                    }
                }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text(stringResource(R.string.main_delete)) }
            },
            dismissButton = { TextButton(onClick = { dialog = Dialog.None }) { Text(stringResource(R.string.main_cancel)) } },
        )
        is Dialog.ExportCoverage -> ChestDialog(
            wood = dialogWood,
            onDismissRequest = { dialog = Dialog.None },
            title = { Text(stringResource(if (d.included > 0) R.string.main_export_coverage_title else R.string.main_export_nothing_title)) },
            text = {
                Text(when {
                    d.included > 0 ->
                        pluralStringResource(R.plurals.main_export_coverage_included, d.included, d.included) + " " +
                            pluralStringResource(R.plurals.main_export_coverage_skipped, d.skipped, d.skipped)
                    d.skipped > 0 -> pluralStringResource(R.plurals.main_export_nothing_all_hardware, d.skipped, d.skipped)
                    else -> stringResource(R.string.main_export_nothing_empty)
                })
            },
            confirmButton = {
                if (d.included > 0) TextButton(onClick = { dialog = Dialog.None; startExport() }) { Text(stringResource(R.string.main_export_continue)) }
                else TextButton(onClick = { dialog = Dialog.None }) { Text(stringResource(R.string.main_ok)) }
            },
            dismissButton = { if (d.included > 0) TextButton(onClick = { dialog = Dialog.None }) { Text(stringResource(R.string.main_cancel)) } },
        )
        Dialog.ConfirmErase -> ChestDialog(
            wood = dialogWood,
            onDismissRequest = { dialog = Dialog.None },
            title = { Text(stringResource(R.string.main_erase_title)) },
            text = { Text(stringResource(R.string.main_erase_text)) },
            confirmButton = {
                TextButton(onClick = {
                    dialog = Dialog.None
                    run(context.getString(R.string.main_erasing)) {
                        // Erasing can't be undone, least of all for secure-element passkeys: only the phone's owner may do it.
                        activity.confirmUser(context.getString(R.string.main_erase_vault))
                        withContext(Dispatchers.IO) { Vault.get(context).wipeEverything() }
                        context.getString(R.string.main_vault_erased)
                    }
                }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text(stringResource(R.string.main_erase)) }
            },
            dismissButton = { TextButton(onClick = { dialog = Dialog.None }) { Text(stringResource(R.string.main_cancel)) } },
        )
    }
}

private class Loaded(
    val passkeys: List<PasskeyEntry>,
    val hasBackupPassword: Boolean,
    val fetchIcons: Boolean,
    val icons: Map<String, ImageBitmap>,
    val lastSignalAt: Long?,
    val signalLog: List<SignalEvent>,
)

/**
 * Assigns each site one of 12 evenly spaced hues. A site's preferred hue comes from a hash of its
 * RP ID (so it stays the same over time); if a site earlier in the list already took that hue,
 * the next free one is used, so sites on screen never share a colour (up to 12 sites).
 */
private fun assignSiteHues(rpIds: List<String>): Map<String, Float> {
    val taken = BooleanArray(12)
    return rpIds.distinct().associateWith { rpId ->
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(rpId.lowercase().toByteArray())
        var slot = (digest[0].toInt() and 0xff) % 12
        if (taken.any { !it }) while (taken[slot]) slot = (slot + 1) % 12
        taken[slot] = true
        slot * 30f
    }
}

/** Container and content colours for a site hue, tuned for light and dark themes. */
@Composable
private fun siteColors(hue: Float): Pair<Color, Color> =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color.hsl(hue, 0.60f, 0.30f) to Color.hsl(hue, 0.80f, 0.82f)
    else Color.hsl(hue, 0.90f, 0.86f) to Color.hsl(hue, 0.80f, 0.30f)

@Composable
internal fun LockedScreen(onUnlock: () -> Unit, wood: WoodPalette?, part: LidPart = LidPart.All) {
    if (part == LidPart.Plain || part == LidPart.CutUp || part == LidPart.CutDown) {
        val scheme = MaterialTheme.colorScheme
        val bare = if (wood != null) Modifier.chestInterior(wood) else {
            // Steps towards the text colour. On a light background nothing can be brighter than the
            // board, so there the lit cut is only a little darker and the other one clearly so.
            val light = scheme.background.luminance() > 0.5f
            val step = when (part) {
                LidPart.CutUp -> if (light) 0.12f else 0.30f
                LidPart.CutDown -> if (light) 0.30f else 0.14f
                else -> 0f
            }
            Modifier.background(lerp(scheme.background, scheme.onBackground, step))
        }
        Box(Modifier.fillMaxSize().then(bare)) {
            if (wood != null) Box(Modifier.fillMaxSize().drawBehind {
                // Dodge brightens the wood's own colour; plain white would turn it chalky.
                if (part == LidPart.CutUp) drawRect(Color(0xFF606060), blendMode = BlendMode.ColorDodge)
                if (part == LidPart.CutDown) drawRect(Color.Black.copy(alpha = 0.30f))
            })
        }
        return
    }
    // Parts keep the full layout and only hide the rest, so they line up exactly when stacked.
    val others = Modifier.alpha(if (part == LidPart.Logo) 0f else 1f)
    Box(Modifier.fillMaxSize()) {
        if (part == LidPart.Logo) Unit
        else if (wood != null) Box(Modifier.fillMaxSize().chestInterior(wood))
        else Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            val art = @Composable {
                Image(
                    painterResource(R.mipmap.ic_launcher_art), contentDescription = null,
                    // The launcher art has 10% transparent padding per side; scale it to fill the circle.
                    modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.3f; scaleY = 1.3f },
                )
            }
            Box {
                // On the bare boards, only the logo's place: ChestOpening carves the hole it sat in.
                if (part == LidPart.Board) LogoRecess(if (wood != null) 150.dp else 120.dp)
                else if (wood != null) BrassFrame(wood, frameSize = 150.dp, innerSize = 120.dp) { art() }
                else Box(Modifier.size(120.dp).clip(CircleShape)) { art() }
            }
            Text(stringResource(R.string.main_locked),
                style = wood?.style(MaterialTheme.typography.titleLarge)
                    ?: MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onBackground),
                modifier = others.woodTextRelief(wood))
            Box(others) {
                if (wood != null) WoodButton(stringResource(R.string.main_unlock), wood, onUnlock)
                else FilledTonalButton(onClick = onUnlock, colors = deeperTonalColors()) { Text(stringResource(R.string.main_unlock)) }
            }
        }
    }
}

@Composable
private fun SiteAvatar(p: PasskeyEntry, hue: Float, icon: ImageBitmap?) {
    val k = pictureScale()
    if (icon != null) {
        // A neutral disc keeps transparent and dark icons visible in both themes.
        Box(Modifier.size(40.dp * k).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
            Image(icon, contentDescription = null, modifier = Modifier.size(26.dp * k).clip(RoundedCornerShape(6.dp * k)))
        }
    } else {
        val (container, content) = siteColors(hue)
        Box(Modifier.size(40.dp * k).clip(CircleShape).background(container), contentAlignment = Alignment.Center) {
            // Larger than body text so the letter fills the disc about as much as a site icon does. It
            // grows with the disc, not with the text, so it always fits.
            val style = MaterialTheme.typography.titleLarge
            val letter = with(LocalDensity.current) { (style.fontSize.value * k).dp.toSp() }
            val line = with(LocalDensity.current) { (style.lineHeight.value * k).dp.toSp() }
            Text(p.rpId.removePrefix("www.").firstOrNull()?.uppercase() ?: "?",
                style = style.copy(fontSize = letter, lineHeight = line), color = content)
        }
    }
}

/**
 * "Created 5 min ago", "Last used yesterday"… Formatted here in the app's own language, instead of
 * with DateUtils, which follows the phone's language and would mix languages on phones the app has
 * no translation for. For a passkey its site rejected, since when.
 */
@Composable
private fun lastActivity(p: PasskeyEntry): String {
    val res = LocalResources.current
    p.rejectedAt?.let { if (p.hidden) return res.getString(R.string.main_rejected_since, shortDate(res, it)) }
    return p.lastUsedAt?.let { res.getString(R.string.main_last_used_ago, ago(res, it)) }
        ?: res.getString(R.string.main_created_ago, ago(res, p.createdAt))
}

private fun ago(res: Resources, t: Long): String {
    val minutes = (System.currentTimeMillis() - t) / 60_000
    val day = 24 * 60
    return when {
        minutes < 1 -> res.getString(R.string.main_just_now)
        minutes < 60 -> minutes.toInt().let { res.getQuantityString(R.plurals.main_minutes_ago, it, it) }
        minutes < day -> (minutes / 60).toInt().let { res.getQuantityString(R.plurals.main_hours_ago, it, it) }
        minutes < 2 * day -> res.getString(R.string.main_yesterday)
        minutes < 7 * day -> (minutes / day).toInt().let { res.getQuantityString(R.plurals.main_days_ago, it, it) }
        else -> res.getString(R.string.main_on_date, shortDate(res, t))
    }
}

private fun shortDate(res: Resources, t: Long): String =
    java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.forLanguageTag(res.getString(R.string.main_locale_tag)))
        .format(java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()))

/** "today", "yesterday", "3 days ago"…, by the calendar: for a time of which only the day is known. */
internal fun daysAgo(res: Resources, t: Long): String {
    val zone = java.time.ZoneId.systemDefault()
    val days = java.time.temporal.ChronoUnit.DAYS.between(
        java.time.Instant.ofEpochMilli(t).atZone(zone).toLocalDate(), java.time.LocalDate.now(zone)).toInt()
    return when {
        days < 1 -> res.getString(R.string.main_today)
        days == 1 -> res.getString(R.string.main_yesterday)
        days < 7 -> res.getQuantityString(R.plurals.main_days_ago, days, days)
        else -> res.getString(R.string.main_on_date, shortDate(res, t))
    }
}

/** The heading over the passkeys their site no longer accepts. [first] when no other passkey is above it. */
@Composable
private fun RejectedHeading(wood: WoodPalette?, first: Boolean) {
    Text(
        stringResource(R.string.main_rejected_heading),
        style = wood?.style(MaterialTheme.typography.titleSmall)
            ?: MaterialTheme.typography.titleSmall.copy(color = MaterialTheme.colorScheme.primary),
        // Aligned with the headings on the settings page; the wooden list already has space between its items.
        modifier = Modifier
            .padding(start = if (wood != null) 6.dp else 4.dp, top = if (first) 0.dp else if (wood != null) 8.dp else 22.dp, bottom = if (wood != null) 0.dp else 6.dp)
            .woodTextRelief(wood).semantics { heading() },
    )
}

private fun tileShape(first: Boolean, last: Boolean): RoundedCornerShape {
    val top = if (first) 20.dp else 4.dp
    val bottom = if (last) 20.dp else 4.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/** A passkey as a wooden plank, for the optional chest look. */
@Composable
private fun PlankRow(p: PasskeyEntry, hue: Float, icon: ImageBitmap?, wood: WoodPalette, onClick: () -> Unit) {
    // Stable per passkey, so each plank keeps its own grain (and maybe a knot).
    val seed = remember(p.idB64) { (p.idB64.hashCode() and 0xffff) / 97f }
    Plank(seed, wood, onClick = onClick) {
        Row(Modifier.padding(start = 18.dp, end = 20.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val k = pictureScale()
            BrassFrame(wood, frameSize = 54.dp * k, innerSize = 40.dp * k, seed = seed) { SiteAvatar(p, hue, icon) }
            Spacer(Modifier.width(14.dp))
            val t = wood.onPlank()
            Column(Modifier.weight(1f).woodTextRelief(t)) {
                Text(p.label ?: p.accountName.ifEmpty { stringResource(R.string.main_no_name) },
                    style = t.style(MaterialTheme.typography.titleMedium),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(p.rpId, style = t.style(MaterialTheme.typography.bodyMedium, secondary = true),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(lastActivity(p), style = t.style(MaterialTheme.typography.bodySmall, secondary = true))
            }
            // A passkey is one or the other: the secure element only holds P-256 keys.
            if (p.alg.postQuantum) {
                Spacer(Modifier.width(12.dp))
                Box(Modifier.tarnished(wood.aged)) { SilverAtom(size = 40.dp * k) }
            } else if (p.hardware) {
                Spacer(Modifier.width(12.dp))
                Box(Modifier.tarnished(wood.aged)) { SilverChip(size = 40.dp * k) }
            }
        }
    }
}

@Composable
private fun PasskeyRow(p: PasskeyEntry, hue: Float, icon: ImageBitmap?, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        verticalAlignment = Alignment.CenterVertically,
        // A passkey its site rejected: its pictures in grey, its name less prominent.
        leadingContent = { Box(if (p.hidden) Modifier.greyscale() else Modifier) { SiteAvatar(p, hue, icon) } },
        trailingContent = when {
            p.alg.postQuantum -> ({ Box(if (p.hidden) Modifier.greyscale() else Modifier) { MaterialAtom(size = 40.dp * pictureScale()) } })
            p.hardware -> ({ Box(if (p.hidden) Modifier.greyscale() else Modifier) { MaterialChip(size = 40.dp * pictureScale()) } })
            else -> null
        },
        supportingContent = {
            Column {
                Text(p.rpId, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    lastActivity(p),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    ) {
        // A friendly name, if the user set one, stands in for the user name.
        Text(p.label ?: p.accountName.ifEmpty { stringResource(R.string.main_no_name) },
            style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (p.hidden) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified)
    }
}

private val greyscalePaint = Paint().apply { colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) }

/** Draws what it holds without colour. */
private fun Modifier.greyscale() = drawWithContent {
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(Offset.Zero, size), greyscalePaint)
        drawContent()
        canvas.restore()
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(88.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun PassphraseField(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(R.string.main_passphrase)) },
        minLines = 3,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password, // keeps the keyboard from learning the words
        ),
        colors = dialogFieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Text boxes in dialogs get a light fill, half the inset-panel tone (the passphrase box's), so they
 * read as fields: a faint burnt tint on wood, a light secondary container in Material.
 */
@Composable
private fun dialogFieldColors() = MaterialTheme.colorScheme.secondaryContainer.let { it.copy(alpha = it.alpha * 0.5f) }.let {
    OutlinedTextFieldDefaults.colors(focusedContainerColor = it, unfocusedContainerColor = it, disabledContainerColor = it)
}

@Composable
private fun SectionCard(title: String, @DrawableRes icon: Int? = null, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(24.dp * pictureScale()))
                    Spacer(Modifier.width(10.dp))
                }
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit, onErase: (() -> Unit)?) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(message)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // The same in both looks: yellow to try again, red for the destructive erase.
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF2C230), contentColor = Color(0xFF2B2100)),
                ) { Text(stringResource(R.string.main_try_again)) }
                // A brighter red than the wood look's card, with a light edge so it stands out on it.
                if (onErase != null) Button(
                    onClick = onErase,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F), contentColor = Color.White),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.55f)),
                ) { Text(stringResource(R.string.main_erase_vault)) }
            }
        }
    }
}

@Composable
private fun RequirementCard(r: HardwareKeys.Readiness) {
    val text = when (r) {
        HardwareKeys.Readiness.NoStrongBox ->
            stringResource(R.string.main_no_strongbox)
        HardwareKeys.Readiness.HasStrongBox ->
            stringResource(R.string.main_has_strongbox)
        HardwareKeys.Readiness.NoSecureLockScreen ->
            stringResource(R.string.main_no_screen_lock)
        is HardwareKeys.Readiness.NoAuthenticator ->
            stringResource(R.string.main_no_authenticator, r.code)
        HardwareKeys.Readiness.Ready -> ""
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Text(text, modifier = Modifier.padding(16.dp))
    }
}

/**
 * A step of setup still to do (the provider setting, a screen lock): a plank with a brass button
 * in the wooden look ([wood] set), a card with a tonal button otherwise. Not an error, so not red.
 */
@Composable
private fun SetupCard(
    title: String, text: String, wood: WoodPalette?,
    button: String = stringResource(R.string.main_open_settings),
    /** Before the title, such as a warning triangle. */
    @DrawableRes icon: Int? = null,
    /** A second, quieter button after the first: its label and action. */
    secondary: Pair<String, () -> Unit>? = null,
    onOpen: () -> Unit,
) {
    if (wood != null) {
        // On a plank, like the passkeys: same 10 dp sides and 8 dp under the bar.
        val onPlank = wood.onPlank()
        Plank(seed = 23.7f, wood, Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) {
                        WoodIcon(icon, null, wood)
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(title, style = onPlank.style(MaterialTheme.typography.titleMedium), modifier = Modifier.woodTextRelief(onPlank))
                }
                Text(text, style = onPlank.style(MaterialTheme.typography.bodyMedium), modifier = Modifier.woodTextRelief(onPlank))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    WoodButton(button, wood, onOpen)
                    secondary?.let { (label, action) ->
                        TextButton(onClick = action) {
                            Text(label, style = onPlank.style(MaterialTheme.typography.labelLarge), modifier = Modifier.woodTextRelief(onPlank))
                        }
                    }
                }
            }
        }
    } else Box(Modifier.padding(16.dp)) {
        SectionCard(title, icon) {
            Text(text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = onOpen, colors = deeperTonalColors()) { Text(button) }
                secondary?.let { (label, action) -> TextButton(onClick = action) { Text(label) } }
            }
        }
    }
}

/** Opens the QR scanner for using passkeys on a computer (signing in or creating one): a brass-framed button in the wooden look. */
@Composable
private fun QrButton(wood: WoodPalette?, onClick: () -> Unit) {
    val label = stringResource(R.string.main_use_on_computer)
    if (wood == null) {
        // The standard elevation shadow falls mostly below the button and is heavy at 6 dp.
        val shape = FloatingActionButtonDefaults.shape
        FloatingActionButton(
            onClick = onClick,
            shape = shape,
            elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
            modifier = Modifier.floatingShadow(shape),
        ) {
            Icon(painterResource(R.drawable.ic_qr_code_scanner), contentDescription = label, modifier = Modifier.size(28.dp))
        }
        return
    }
    Box(
        Modifier.size(64.dp),
        contentAlignment = Alignment.Center,
    ) {
        Porthole()
        Box(
            Modifier.matchParentSize().clip(CircleShape)
                .semantics { contentDescription = label }
                .clickable(onClickLabel = label, onClick = onClick),
        )
    }
}

/**
 * A ship's porthole: a thick blued-steel frame held by eight bolts, around sea-tinted glass with
 * the symbol behind it. Steel rather than brass,
 * so it doesn't read like the rings that frame each passkey's site icon.
 */
@Composable
private fun Porthole(size: Dp = 64.dp) {
    // Blued steel, so it can't be mistaken for the brass rings around the site icons.
    val steelLight = Color(0xFFD6E1EB); val steel = Color(0xFF8B9DB0); val steelDark = Color(0xFF4A5A6C)
    val steelWall = Color(0xFF36424F); val steelFoot = Color(0xFF1C232B)
    Box(
        Modifier.size(size).drawBehind {
            val c = center
            val r = this.size.minDimension / 2
            val frame = 8.5.dp.toPx()
            val glass = r - frame
            val px = 1.dp.toPx()
            // Its thickness is below the face, so the glass and symbol keep their place.
            raised(Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), r, ICON_DEPTH_DP * px, steelWall, steelFoot, lift = 0f)
            // Frame: a heavy ring, lit from the upper left, with a raised inner lip.
            drawCircle(Brush.linearGradient(listOf(steelLight, steel, steelDark), Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r)), r, c)
            drawCircle(Brush.linearGradient(listOf(steelDark, steel, steelLight), Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r)),
                glass + 1.8f * px, c, style = Stroke(2.4f * px))
            // Eight bolts round the frame: domed heads with a slot.
            val boltR = 1.7f * px; val ring = glass + frame / 2 + 0.3f * px
            for (i in 0 until 8) {
                val a = Math.toRadians(22.5 + i * 45.0)
                val b = c + Offset((kotlin.math.cos(a) * ring).toFloat(), (kotlin.math.sin(a) * ring).toFloat())
                raised(b - Offset(boltR, boltR), Size(2 * boltR, 2 * boltR), boltR, boltR * 0.5f, steelWall, steelFoot, unit = boltR * 0.25f) {
                    drawCircle(Brush.radialGradient(listOf(steelLight, steel, steelDark), center = b - Offset(boltR * 0.4f, boltR * 0.4f), radius = boltR * 1.6f), boltR, b)
                    drawLine(steelDark, b - Offset(boltR * 0.7f, boltR * 0.7f), b + Offset(boltR * 0.7f, boltR * 0.7f), strokeWidth = 0.6f * px)
                }
            }
            // Sea glass: deep green-blue, darker at the rim (thick glass), with a shadow from the frame.
            drawCircle(Brush.radialGradient(listOf(Color(0xFF2F5B5E), Color(0xFF173436), Color(0xFF0B1A1C)), center = c - Offset(glass * 0.2f, glass * 0.25f), radius = glass * 1.3f), glass, c)
            drawCircle(Brush.radialGradient(0.75f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f), center = c, radius = glass), glass, c)
        }.drawWithContent {
            drawContent()
            // Reflections on top of the symbol: a bright sky streak upper left and a soft glint lower right.
            val c = center
            val glass = this.size.minDimension / 2 - 8.5.dp.toPx()
            drawArc(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0f)), c - Offset(glass, glass), c),
                startAngle = 195f, sweepAngle = 70f, useCenter = false,
                topLeft = c - Offset(glass * 0.78f, glass * 0.78f), size = Size(glass * 1.56f, glass * 1.56f), style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.18f), Color.Transparent), center = c + Offset(glass * 0.45f, glass * 0.5f), radius = glass * 0.4f),
                glass * 0.4f, c + Offset(glass * 0.45f, glass * 0.5f))
        },
        contentAlignment = Alignment.Center,
    ) {
        // The symbol behind the glass: pale, tinted by the water.
        Icon(painterResource(R.drawable.ic_qr_code_scanner), contentDescription = null,
            tint = Color(0xFFD9E8E2), modifier = Modifier.size(28.dp))
    }
}


/** The app's screens, by how deep they are; going deeper slides forward, shallower slides back. */
private enum class Screen(val depth: Int) { Home(0), Settings(1), Scanner(1), Algorithms(2), Storage(2), Signals(2), Credits(2) }

/**
 * The slide between screens. Each screen paints its own opaque background, so no fading is
 * needed: going forward the new screen slides in over the old one from the right, which drifts a
 * little to the left beneath it; going back the top screen slides out to the right.
 */
internal fun screenSlide(forward: Boolean): ContentTransform {
    val spec = tween<IntOffset>(320, easing = FastOutSlowInEasing)
    return if (forward) {
        (slideInHorizontally(spec) { it } togetherWith slideOutHorizontally(spec) { -it / 4 }).apply { targetContentZIndex = 1f }
    } else {
        (slideInHorizontally(spec) { -it / 4 } togetherWith slideOutHorizontally(spec) { it }).apply { targetContentZIndex = 0f }
    }
}

/** Before the app's screens: the first-launch notice, then the lock screen. */
private enum class Gate { Disclaimer, Locked, Open }

/** Top-bar button that opens the sort menu. Choosing the current order again reverses it. */
/** The search box in the title bar: opens focused with the keyboard up, in wood text on the wooden look. */
@Composable
private fun SearchField(query: String, onChange: (String) -> Unit, wood: WoodPalette?) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    val base = MaterialTheme.typography.titleLarge
    val style = wood?.style(base) ?: base.copy(color = MaterialTheme.colorScheme.onSurface)
    val hint = wood?.style(base, secondary = true) ?: base.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    BasicTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        textStyle = style,
        cursorBrush = SolidColor(wood?.text ?: MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        modifier = Modifier.fillMaxWidth().focusRequester(focus).woodTextRelief(wood),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text(stringResource(R.string.main_search), style = hint)
                inner()
            }
        },
    )
}

/** One width for the sort menu in both themes. */
private val SortMenuWidth = 208.dp

@Composable
private fun SortButton(wood: WoodPalette?) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { TopBarIcon(R.drawable.ic_sort, stringResource(R.string.main_sort_passkeys), wood) }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            // The menu's own surface is invisible: the card or plank inside draws the look and the shadow.
            containerColor = Color.Transparent,
            shadowElevation = 0.dp,
            tonalElevation = 0.dp,
        ) {
            val items = @Composable {
                SortKey.entries.forEach { k ->
                    val selected = k == SortOrder.key
                    val direction = if (selected && SortOrder.reversed) k.reversedLabel else k.naturalLabel
                    val onPlank = wood?.onPlank()
                    val titleStyle = (onPlank?.style(MaterialTheme.typography.bodyLarge)
                        ?: MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface))
                        .copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                    val subStyle = onPlank?.style(MaterialTheme.typography.bodySmall, secondary = true)
                        ?: MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(k.label, style = titleStyle, modifier = Modifier.woodTextRelief(onPlank))
                                Text(direction, style = subStyle, modifier = Modifier.woodTextRelief(onPlank))
                            }
                        },
                        trailingIcon = if (selected) ({
                            WoodIcon(if (SortOrder.reversed) R.drawable.ic_arrow_upward else R.drawable.ic_arrow_downward,
                                null, onPlank, secondary = true)
                        }) else null,
                        onClick = { SortOrder.choose(context, k); open = false },
                        // The arrow has 4 dp of empty space in its own drawing: 4 dp less on the right
                        // makes the visible gap match the 16 dp before the text.
                        contentPadding = PaddingValues(start = 16.dp, end = 12.dp),
                    )
                }
            }
            // The menu clips at its content's edge: a clear margin leaves room for the shadow.
            Box(Modifier.padding(start = 10.dp, end = 10.dp, top = 2.dp, bottom = 12.dp)) {
                if (wood != null) Plank(
                    seed = 19.3f, wood, Modifier.width(SortMenuWidth).floatingShadow(RoundedCornerShape(4.dp), alpha = 0.55f),
                    castShadow = false,
                ) { Column(Modifier.padding(vertical = 6.dp)) { items() } }
                else {
                    val shape = MaterialTheme.shapes.extraSmall
                    Column(
                        Modifier.width(SortMenuWidth).floatingShadow(shape)
                            .background(MaterialTheme.colorScheme.surfaceContainer, shape).padding(vertical = 8.dp),
                    ) { items() }
                }
            }
        }
    }
}

/** Time to notice a snackbar appeared, then read it at about 3.5 words a second. */
private const val NOTICE_MS = 1_500L
private const val PER_WORD_MS = 290L

/**
 * Shows [message] with the shorter of Compose's two durations that leaves time to notice and read
 * it: 4 s for up to 8 words, such as "Passkey deleted", 10 s for anything longer, such as advice or
 * an error. Android lengthens both when its accessibility setting for time to read asks for it.
 */
internal suspend fun SnackbarHostState.showMessage(message: String) {
    val readingMs = NOTICE_MS + message.trim().split(Regex("\\s+")).size * PER_WORD_MS
    showSnackbar(message, duration = if (readingMs <= 4_000L) SnackbarDuration.Short else SnackbarDuration.Long)
}
