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
    /** The account is now called [newName]; it was [oldName]. The name shown in the list, or the user name if only that changed. */
    class Renamed(override val passkey: PasskeyEntry, val oldName: String, val newName: String) : SignalChange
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
            old.accountName != new.accountName -> SignalChange.Renamed(new, old.accountName, new.accountName)
            // Not shown in the list while there is a display name, but the sign-in prompt shows it.
            old.userName != new.userName -> SignalChange.Renamed(new, old.userName, new.userName)
            else -> null
        }
    }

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
