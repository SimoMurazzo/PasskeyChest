package app.passkeychest.provider

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import app.passkeychest.R
import app.passkeychest.ui.MainActivity
import app.passkeychest.util.B64
import app.passkeychest.vault.PasskeyEntry
import app.passkeychest.vault.SignalChange

/**
 * Tells the user when a signal from a site changed a passkey: hid it, offered it again or renamed
 * its account. A signal that changes nothing (sites may repeat theirs at every sign-in) posts
 * nothing. Needs the notification permission, asked for once after the vault is unlocked.
 *
 * The notifications are private: where the phone hides sensitive content on its lock screen, only
 * [R.string.notify_public] shows there, without the site and account. Where it shows all content,
 * so does the lock screen; an app can't override that.
 */
object SignalNotifications {
    const val CHANNEL = "passkey_updates"

    /** Whether these notifications can appear: allowed for the app, and their channel not turned off. */
    fun enabled(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun ensureChannel(context: Context) {
        // High: shown as a banner, since a passkey that stops being offered is worth noticing at once. The user can lower it.
        val channel = NotificationChannel(CHANNEL, context.getString(R.string.settings_signals), NotificationManager.IMPORTANCE_HIGH)
            .apply { description = context.getString(R.string.notify_channel_description) }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    internal fun post(context: Context, changes: List<SignalChange>) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (changes.isEmpty() || !manager.areNotificationsEnabled()) return
        ensureChannel(context)
        // One notification per account and kind of change; a later one of the same kind replaces it.
        val groups = changes.groupBy { Triple(it.passkey.rpId, B64.encode(it.passkey.userId), it::class) }
        for ((key, group) in groups) {
            val (site, account, kind) = key
            // Hidden and offered again undo each other: the older of the two would no longer be true.
            // Unless this signal did both, to different passkeys of the account: then both are told.
            opposite[kind]?.let { Triple(site, account, it) }?.takeIf { it !in groups }?.let { manager.cancel(it.hashCode()) }
            val (title, text) = describe(context, group)
            manager.notify(key.hashCode(), build(context, title, text))
        }
    }

    private val opposite = mapOf(
        SignalChange.Hidden::class to SignalChange.ShownAgain::class,
        SignalChange.ShownAgain::class to SignalChange.Hidden::class,
    )

    /** The title and text for [changes] of one kind to one account. */
    private fun describe(context: Context, changes: List<SignalChange>): Pair<String, String> {
        val res = context.resources
        val first = changes.first()
        val site = first.passkey.rpId
        val name = shownName(first.passkey)
        return when (first) {
            is SignalChange.Hidden -> res.getQuantityString(R.plurals.notify_hidden_title, changes.size, site, changes.size) to
                res.getQuantityString(R.plurals.notify_hidden_text, changes.size, name)
            is SignalChange.ShownAgain -> res.getQuantityString(R.plurals.notify_shown_title, changes.size, site, changes.size) to
                res.getQuantityString(R.plurals.notify_shown_text, changes.size, name)
            is SignalChange.Renamed -> context.getString(R.string.notify_renamed_title, site) to
                if (first.oldUserName == null) context.getString(R.string.notify_renamed_text, first.oldName, first.newName)
                else context.getString(R.string.notify_renamed_user_text, first.oldName, first.newName, first.oldUserName, first.newUserName)
        }
    }

    /** The name the passkey list shows. */
    private fun shownName(p: PasskeyEntry) = p.label ?: p.accountName

    private fun build(context: Context, title: String, text: String): Notification {
        val open = PendingIntent.getActivity(context, 0,
            Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_SHOW_SIGNALS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val public = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_key)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.getString(R.string.notify_public))
            .build()
        return Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_key)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setCategory(Notification.CATEGORY_STATUS)
            .build()
    }
}
