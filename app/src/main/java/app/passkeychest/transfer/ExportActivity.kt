package app.passkeychest.transfer

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.passkeychest.IdleExit
import app.passkeychest.R
import app.passkeychest.backup.exportAll
import app.passkeychest.crypto.HardwareKeys
import app.passkeychest.hybrid.Hybrid
import app.passkeychest.provider.SignalService
import app.passkeychest.ui.AppTheme
import app.passkeychest.ui.ChestTheme
import app.passkeychest.ui.Disclaimer
import app.passkeychest.ui.ExportScreen
import app.passkeychest.ui.followAppLanguage
import app.passkeychest.ui.withSecrets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Another app asks to import passkeys, and the user picked PasskeyChest on Google Play Services'
 * screen, which starts this one. Shows who asks, lets the user choose the passkeys, and writes
 * them where Play Services says. Nothing here is deleted or changed.
 */
class ExportActivity : ComponentActivity() {
    private companion object {
        const val TAG = "ChestTransfer"
        const val EXTRA_ID = "androidx.credentials.providerevents.extra.CREDENTIAL_ID"
    }

    private var holdsProcess = false

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(newBase)
        followAppLanguage(newBase)
    }

    /**
     * Only Play Services knows the ID, and Android vouches for the calling package. The app that
     * asks is the one Play Services names.
     */
    private fun requester(): OtherApp? {
        if (callingPackage != Hybrid.PLAY_SERVICES || !SignalService.hasPlayServices(this)) return null
        if (!ExportOffer.isOurId(this, intent.getStringExtra(EXTRA_ID)) || intent.data?.scheme != "content") return null
        return OtherApp.of(this, intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val app = requester()
        if (app == null || !Disclaimer.accepted(this) || HardwareKeys.readiness(this) != HardwareKeys.Readiness.Ready) {
            Log.w(TAG, "Export refused")
            finish()
            return
        }
        enableEdgeToEdge()
        setRecentsScreenshotEnabled(false)
        AppTheme.load(this)
        setContent { ChestTheme { ExportScreen(this, app) } }
    }

    override fun onStart() {
        super.onStart()
        if (!holdsProcess) { IdleExit.acquire(); holdsProcess = true }
    }

    /** Leaving the screen ends the request, so that an unlocked list isn't left behind. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }

    override fun onDestroy() {
        if (holdsProcess) { holdsProcess = false; IdleExit.release() }
        super.onDestroy()
    }

    /** Sends the passkeys with these [ids], after a fingerprint or PIN for a prompt that names the app. */
    internal suspend fun send(ids: Set<String>, app: OtherApp) {
        val data = withSecrets(
            getString(R.string.transfer_export_prompt, app.name), resources.getQuantityString(R.plurals.transfer_export_selected, ids.size, ids.size),
            getString(R.string.transfer_export_prompt_description, app.name),
        ) { vault, session ->
            val items = vault.exportAll(session, ids)
            try { CxfWriter.write(items) } finally { items.forEach { it.privateKey.fill(0); it.prfKey.fill(0) } }
        }
        try {
            withContext(Dispatchers.IO) { contentResolver.openOutputStream(intent.data!!, "wt")!!.use { it.write(data) } }
        } catch (e: Exception) {
            // Its text may name the address, nothing of what was sent.
            throw TransferException(R.string.transfer_send_failed, e)
        } finally {
            data.fill(0)
        }
        setResult(RESULT_OK, Intent())
    }
}
