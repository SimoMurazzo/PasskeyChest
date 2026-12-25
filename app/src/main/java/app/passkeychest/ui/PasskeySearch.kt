package app.passkeychest.ui

import app.passkeychest.vault.PasskeyEntry

/**
 * Whether a passkey matches the search box: every word typed appears, ignoring case, in its name,
 * account (user name or display name) or site (domain or the site's own name). Blank matches all.
 */
internal fun matchesSearch(p: PasskeyEntry, query: String): Boolean {
    val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return true
    val fields = listOfNotNull(p.label, p.userName, p.userDisplayName, p.rpId, p.rpName)
    return words.all { w -> fields.any { it.contains(w, ignoreCase = true) } }
}
