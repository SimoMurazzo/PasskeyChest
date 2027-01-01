package app.passkeychest.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.passkeychest.R
import app.passkeychest.vault.SignalEvent
import app.passkeychest.webauthn.WebAuthn
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * What sites changed about the passkeys in the last 7 days (see SignalEvent), each with the
 * browser or app that sent the signal, and the way to the notification settings for such changes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SignalsScreen(
    wood: WoodPalette?,
    /** Newest first. */
    events: List<SignalEvent>,
    /** When a site last sent an update about a passkey here, also one that changed nothing. */
    lastSignalAt: Long?,
    notificationsOn: Boolean,
    onNotifications: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val note = MaterialTheme.typography.bodyLarge.copy(color = wood?.textSecondary ?: MaterialTheme.colorScheme.onSurfaceVariant)
    val time = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.forLanguageTag(stringResource(R.string.main_locale_tag)))

    Box(Modifier.fillMaxSize()) {
        if (wood != null) Box(Modifier.fillMaxSize().chestInterior(wood))
        Scaffold(
            containerColor = if (wood != null) Color.Transparent else MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = woodTopBarColors(wood),
                    title = { WoodTitle(stringResource(R.string.settings_signals), wood) },
                    navigationIcon = {
                        IconButton(onClick = onBack) { TopBarIcon(R.drawable.ic_arrow_back, stringResource(R.string.settings_back), wood) }
                    },
                )
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.settings_signals_intro),
                    style = note,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp).woodTextRelief(wood),
                )
                Section(stringResource(R.string.settings_signals_section_recent), wood, seed = 12.3f) {
                    if (events.isEmpty()) Item(
                        wood, R.drawable.ic_info, stringResource(R.string.settings_signals_empty),
                        lastSignalAt?.let { stringResource(R.string.settings_signals_last, daysAgo(LocalResources.current, it)) }
                            ?: stringResource(R.string.settings_signals_none),
                        enabled = true, onClick = null,
                    )
                    for (e in events) Item(wood, e.icon, e.title(), e.summary(time.format(Date(e.at))), enabled = true, onClick = null)
                }
                Section(stringResource(R.string.settings_signals_section_notifications), wood, seed = 77.1f) {
                    Item(
                        wood, R.drawable.ic_notifications, stringResource(R.string.settings_signals_notifications),
                        stringResource(if (notificationsOn) R.string.settings_signals_notifications_on else R.string.settings_signals_notifications_off_summary),
                        enabled = true, onClick = onNotifications,
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

private val SignalEvent.icon: Int
    get() = when (kind) {
        SignalEvent.Kind.Hidden -> R.drawable.ic_close
        SignalEvent.Kind.ShownAgain -> R.drawable.ic_check
        SignalEvent.Kind.Renamed -> R.drawable.ic_autorenew
    }

@Composable
private fun SignalEvent.title(): String = when (kind) {
    SignalEvent.Kind.Hidden -> stringResource(R.string.settings_signals_hidden, account)
    SignalEvent.Kind.ShownAgain -> stringResource(R.string.settings_signals_shown, account)
    SignalEvent.Kind.Renamed -> stringResource(R.string.settings_signals_renamed, oldName ?: account, newName ?: account)
}

/** The site, [time] and sender; for a browser, also the website when it isn't the passkey's site itself. */
@Composable
private fun SignalEvent.summary(time: String): String {
    val page = senderOrigin?.let { WebAuthn.hostAndPort(it) ?: it }
    val user = if (oldUserName != null && newUserName != null) stringResource(R.string.settings_signals_user_name, oldUserName, newUserName) + "\n" else ""
    return user + when {
        page == null -> stringResource(R.string.settings_signals_event_app, rpId, time, senderPackage)
        page == rpId.lowercase() -> stringResource(R.string.settings_signals_event_browser, rpId, time, senderPackage)
        else -> stringResource(R.string.settings_signals_event_page, rpId, time, page, senderPackage)
    }
}
