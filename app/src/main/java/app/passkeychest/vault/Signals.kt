package app.passkeychest.vault

import app.passkeychest.util.B64
import org.json.JSONException
import org.json.JSONObject

/**
 * What a site says about its passkeys (WebAuthn Level 3, 5.1.10, the signal methods). A signal
 * never deletes anything: a passkey the site no longer accepts is hidden (see [PasskeyEntry.hidden]).
 */
internal sealed interface Signal {
    val rpId: String

    /** Whether it is about [p]; for [AllAccepted], also when [p] is one of the accepted ones. */
    fun concerns(p: PasskeyEntry): Boolean

    /** The site doesn't know this passkey. */
    class Unknown(override val rpId: String, val credentialId: ByteArray) : Signal {
        override fun concerns(p: PasskeyEntry) = p.rpId == rpId && p.credentialId.contentEquals(credentialId)
    }

    /** The complete list of passkeys the site accepts for an account; empty if it accepts none. */
    class AllAccepted(override val rpId: String, val userId: ByteArray, val credentialIds: List<ByteArray>) : Signal {
        override fun concerns(p: PasskeyEntry) = p.rpId == rpId && p.userId.contentEquals(userId)
        fun accepts(p: PasskeyEntry) = credentialIds.any { it.contentEquals(p.credentialId) }
    }

    /** The account's current names. */
    class UserDetails(override val rpId: String, val userId: ByteArray, val name: String, val displayName: String) : Signal {
        override fun concerns(p: PasskeyEntry) = p.rpId == rpId && p.userId.contentEquals(userId)
    }

    companion object {
        /** Longest request read. A list of accepted passkeys is far shorter. */
        const val MAX_JSON = 64 * 1024
        /** Longest account name stored from a signal. */
        const val MAX_NAME = 256

        // Jetpack's names for the three requests (androidx.credentials.Signal…Request).
        private const val TYPE_UNKNOWN = "androidx.credentials.SIGNAL_UNKNOWN_CREDENTIAL_STATE_REQUEST_TYPE"
        private const val TYPE_ALL_ACCEPTED = "androidx.credentials.SIGNAL_ALL_ACCEPTED_CREDENTIALS_REQUEST_TYPE"
        private const val TYPE_USER_DETAILS = "androidx.credentials.SIGNAL_CURRENT_USER_DETAILS_STATE_REQUEST_TYPE"

        /** The signal in a request of [type] with this [json], or null if it isn't a well-formed one. */
        fun parse(type: String, json: String): Signal? {
            if (json.length > MAX_JSON) return null
            return try {
                val o = JSONObject(json)
                when (type) {
                    TYPE_UNKNOWN -> Unknown(o.string("rpId"), B64.decode(o.string("credentialId")))
                    TYPE_ALL_ACCEPTED -> {
                        val ids = o.getJSONArray("allAcceptedCredentialIds")
                        AllAccepted(o.string("rpId"), B64.decode(o.string("userId")),
                            (0 until ids.length()).map { B64.decode(ids.get(it) as? String ?: throw JSONException("Not a string")) })
                    }
                    TYPE_USER_DETAILS -> UserDetails(o.string("rpId"), B64.decode(o.string("userId")), o.string("name"), o.string("displayName"))
                    else -> null
                }
            } catch (_: JSONException) {
                null
            } catch (_: IllegalArgumentException) { // not base64url
                null
            }
        }

        /** Unlike getString, accepts nothing but a string. */
        private fun JSONObject.string(key: String) = get(key) as? String ?: throw JSONException("$key is not a string")
    }
}

/**
 * [passkeys] after [signal], received at [now]. Returns the same list if nothing changes, so that
 * the vault isn't rewritten: sites may repeat their signals at every sign-in.
 */
internal fun applySignal(passkeys: List<PasskeyEntry>, signal: Signal, now: Long): List<PasskeyEntry> {
    val updated = passkeys.map { p ->
        if (!signal.concerns(p)) p else when (signal) {
            is Signal.Unknown -> p.rejected(now)
            is Signal.AllAccepted -> if (signal.accepts(p)) p.accepted() else p.rejected(now)
            is Signal.UserDetails -> p.renamedAccount(signal)
        }
    }
    return if (updated.indices.all { updated[it] === passkeys[it] }) passkeys else updated
}

/** What a signal changed about one passkey that the user would want to know. */
internal sealed interface SignalChange {
    val passkey: PasskeyEntry
    /** No longer offered at sign-in. */
    class Hidden(override val passkey: PasskeyEntry) : SignalChange
    /** Offered at sign-in again. */
    class ShownAgain(override val passkey: PasskeyEntry) : SignalChange
    /**
     * The account is now called [newName]; it was [oldName]. The name shown in the list, or the user
     * name if only that changed. When the user name changed too, and isn't what [oldName] and
     * [newName] already show, it is in [oldUserName] and [newUserName]: the sign-in prompt shows it.
     */
    class Renamed(
        override val passkey: PasskeyEntry, val oldName: String, val newName: String,
        val oldUserName: String? = null, val newUserName: String? = null,
    ) : SignalChange
}

/**
 * The changes from [before] to [after] (the same passkeys, in the same order) worth telling the
 * user. Not a rejection of a passkey the user chose to keep offering, nor the site accepting it again:
 * neither changes what is offered.
 */
internal fun signalChanges(before: List<PasskeyEntry>, after: List<PasskeyEntry>): List<SignalChange> =
    before.zip(after).mapNotNull { (old, new) ->
        when {
            old === new -> null
            !old.hidden && new.hidden -> SignalChange.Hidden(new)
            old.hidden && !new.hidden -> SignalChange.ShownAgain(new)
            old.accountName != new.accountName ->
                if (old.userName == new.userName || old.accountName == old.userName && new.accountName == new.userName)
                    SignalChange.Renamed(new, old.accountName, new.accountName)
                else SignalChange.Renamed(new, old.accountName, new.accountName, old.userName, new.userName)
            // Not shown in the list while there is a display name, but the sign-in prompt shows it.
            old.userName != new.userName -> SignalChange.Renamed(new, old.userName, new.userName)
            else -> null
        }
    }

/** Who sent a signal, as checked: the browser or app, and for a browser the website it vouches for. */
internal class SignalSender(val packageName: String, val origin: String?)

/**
 * One change a signal made, kept for the "Updates from sites" page: what happened to which
 * passkey, when, and who sent the signal. [account] is the passkey's name in the list at the time.
 */
internal class SignalEvent(
    val at: Long, val rpId: String, val account: String, val kind: Kind,
    /** For [Kind.Renamed]: the account's name before and after. */
    val oldName: String?, val newName: String?,
    /** For [Kind.Renamed]: the user name before and after, when it changed too (see [SignalChange.Renamed]). */
    val oldUserName: String?, val newUserName: String?,
    val senderPackage: String,
    /** The website that sent it, for a browser; null for an app. */
    val senderOrigin: String?,
) {
    enum class Kind(val key: String) { Hidden("hidden"), ShownAgain("shown"), Renamed("renamed") }

    fun toJson(): JSONObject = JSONObject()
        .put("at", at).put("rpId", rpId).put("account", account).put("kind", kind.key)
        .put("oldName", oldName).put("newName", newName)
        .put("oldUserName", oldUserName).put("newUserName", newUserName)
        .put("senderPackage", senderPackage).put("senderOrigin", senderOrigin)

    companion object {
        /** How long a change stays listed. */
        const val KEPT_MS = 7 * 24 * 60 * 60 * 1000L

        /** Null for an entry of a kind this version doesn't know. */
        fun fromJson(o: JSONObject): SignalEvent? {
            val kind = Kind.entries.firstOrNull { it.key == o.optString("kind") } ?: return null
            fun text(key: String) = if (o.has(key)) o.getString(key) else null
            return SignalEvent(o.getLong("at"), o.getString("rpId"), o.getString("account"), kind,
                text("oldName"), text("newName"), text("oldUserName"), text("newUserName"), o.getString("senderPackage"), text("senderOrigin"))
        }
    }
}

/**
 * [changes], made at [now] by a signal from [sender], as entries for the list of recent changes.
 * A rename is one entry however many passkeys the account has: it is the account that was renamed.
 */
internal fun signalEvents(changes: List<SignalChange>, sender: SignalSender, now: Long): List<SignalEvent> = changes.map { c ->
    val kind = when (c) {
        is SignalChange.Hidden -> SignalEvent.Kind.Hidden
        is SignalChange.ShownAgain -> SignalEvent.Kind.ShownAgain
        is SignalChange.Renamed -> SignalEvent.Kind.Renamed
    }
    val renamed = c as? SignalChange.Renamed
    SignalEvent(now, c.passkey.rpId, renamed?.newName ?: c.passkey.label ?: c.passkey.accountName, kind, renamed?.oldName, renamed?.newName,
        renamed?.oldUserName, renamed?.newUserName, sender.packageName, sender.origin)
}.distinctBy { if (it.kind == SignalEvent.Kind.Renamed) listOf(it.rpId, it.oldName, it.newName, it.oldUserName, it.newUserName) else it }

/** The entries not older than [SignalEvent.KEPT_MS] at [now]. */
internal fun List<SignalEvent>.recent(now: Long): List<SignalEvent> = filter { now - it.at < SignalEvent.KEPT_MS }

/** Characters that change the direction text is drawn in, which can make one name read as another. */
private const val DIRECTION_CONTROLS = "\u061C\u200E\u200F\u202A\u202B\u202C\u202D\u202E\u2066\u2067\u2068\u2069"

/**
 * [name] as one line of plain text: line breaks and other control characters become spaces and
 * direction controls are dropped, so a name from a signal can't push the prompt's other text
 * around or be drawn in another order than it was sent.
 */
internal fun singleLine(name: String): String = name
    .filterNot { it in DIRECTION_CONTROLS }
    .map { if (it.isISOControl() || it == '\u2028' || it == '\u2029') ' ' else it }
    .joinToString("").trim().replace(Regex(" {2,}"), " ")

/** Keeps the date of the first rejection, and the user's choice to go on offering the passkey. */
private fun PasskeyEntry.rejected(now: Long) = if (rejectedAt != null) this else withRejection(now, keptByUser = false)

private fun PasskeyEntry.accepted() = if (rejectedAt == null) this else withRejection(null, keptByUser = false)

private fun PasskeyEntry.renamedAccount(s: Signal.UserDetails): PasskeyEntry {
    val name = singleLine(s.name).take(Signal.MAX_NAME).ifEmpty { userName }
    val displayName = singleLine(s.displayName).take(Signal.MAX_NAME).ifEmpty { null }
    if (name == userName && displayName == userDisplayName) return this
    val renamed = withAccount(name, displayName)
    // A name the user chose stays. "Alice (old)" was made by the app from the account's name, so it follows it.
    val oldWord = OLD_WORDS.firstOrNull { label != null && label != accountName && label == oldLabel(accountName, it) }
    return if (oldWord == null) renamed else renamed.withLabel(oldLabel(renamed.accountName, oldWord))
}
