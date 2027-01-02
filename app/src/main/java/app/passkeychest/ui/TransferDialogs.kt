package app.passkeychest.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.passkeychest.R
import app.passkeychest.transfer.OtherApp
import app.passkeychest.transfer.ReceivedPasskeys

/** A warning in the error colours, in both looks. */
@Composable
internal fun NoticeCard(text: String) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Text(text, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
    }
}

/** Before an import from another app: what that app may send, and what is kept of it. */
@Composable
internal fun TransferIntroDialog(wood: WoodPalette?, onDismiss: () -> Unit, onContinue: () -> Unit) = ChestDialog(
    wood = wood,
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.transfer_import)) },
    text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(stringResource(R.string.transfer_import_intro)) } },
    confirmButton = { TextButton(onClick = onContinue) { Text(stringResource(R.string.transfer_continue)) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.main_cancel)) } },
)

/** What another app sent, before any of it is stored. */
@Composable
internal fun TransferReviewDialog(wood: WoodPalette?, received: ReceivedPasskeys, from: OtherApp?, onDismiss: () -> Unit, onImport: () -> Unit) {
    val any = received.passkeys.isNotEmpty()
    ChestDialog(
        wood = wood,
        // Only the buttons close it: a tap beside it would throw away what was received.
        onDismissRequest = { },
        title = { Text(stringResource(if (any) R.string.transfer_review_title else R.string.transfer_none_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(when {
                    from == null -> stringResource(R.string.transfer_from_unknown)
                    else -> stringResource(R.string.transfer_from, from.name, from.packageName)
                })
                if (any) Text(received.passkeys.joinToString("\n") { p ->
                    val account = p.userDisplayName ?: p.userName
                    "• ${p.rpId}" + if (account.isBlank()) "" else " – $account"
                })
                else Text(stringResource(R.string.transfer_none))
                if (received.withoutPrf > 0) Text(pluralStringResource(R.plurals.transfer_without_prf, received.withoutPrf, received.withoutPrf))
                if (received.unusable > 0) Text(pluralStringResource(R.plurals.transfer_unusable, received.unusable, received.unusable))
                if (received.others > 0) Text(pluralStringResource(R.plurals.transfer_others, received.others, received.others))
            }
        },
        confirmButton = {
            if (any) TextButton(onClick = onImport) { Text(stringResource(R.string.main_import)) }
            else TextButton(onClick = onDismiss) { Text(stringResource(R.string.transfer_done)) }
        },
        dismissButton = if (any) ({ TextButton(onClick = onDismiss) { Text(stringResource(R.string.main_cancel)) } }) else null,
    )
}
