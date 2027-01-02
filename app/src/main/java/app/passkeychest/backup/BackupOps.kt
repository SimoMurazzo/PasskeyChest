package app.passkeychest.backup

import app.passkeychest.util.B64
import app.passkeychest.vault.PasskeySecret
import app.passkeychest.vault.SecretSession
import app.passkeychest.vault.Vault

/**
 * Decrypts every passkey for export, or only those with an ID in [only], except those kept in the secure element, whose keys can't
 * leave it. Requires an authorized [session]. The caller wipes the keys of the returned list; if
 * a passkey can't be decrypted, the ones decrypted so far are wiped here.
 */
fun Vault.exportAll(session: SecretSession, only: Set<String>? = null): List<BackupPasskey> {
    val out = ArrayList<BackupPasskey>()
    try {
        for (e in passkeys()) {
            if (e.hardware || only != null && e.idB64 !in only) continue
            val s = secretOf(e, session)
            out += BackupPasskey(e.credentialId, e.rpId, e.rpName, e.userId, e.userName, e.userDisplayName, e.alg, e.createdAt, s.privateKey, s.prfKey, e.label, e.backupEligible, e.prfUsed,
                rejectedAt = e.rejectedAt.takeIf { e.hidden })
        }
        return out
    } catch (t: Throwable) {
        out.forEach { it.privateKey.fill(0); it.prfKey.fill(0) }
        throw t
    }
}

class ImportResult(val imported: Int, val skipped: Int)

/**
 * Adds passkeys from a backup, or from another app ([fromBackup] false). An import only ever adds: it never deletes or replaces a passkey
 * on this device. The only entries skipped are those whose credential ID is already here.
 *
 * A backup may hold several passkeys of one account (a current one and "(old)" ones); they keep
 * the names they had. Where the import adds a passkey to an account that already had one on this
 * device, the most recently created passkey of that account is left as it is and the others are
 * marked "(old)", as when a site registers a second passkey (see [Vault.add]).
 */
fun Vault.importAll(session: SecretSession, items: List<BackupPasskey>, fromBackup: Boolean = true): ImportResult {
    val current = passkeys()
    val existing = current.map { it.idB64 }.toMutableSet()
    val accountsBefore = current.map { it.rpId to B64.encode(it.userId) }.toSet()
    val joined = LinkedHashMap<Pair<String, String>, Pair<String, ByteArray>>()
    var imported = 0
    for (p in items) {
        val secret = PasskeySecret(p.privateKey, p.prfKey)
        try {
            val id = B64.encode(p.credentialId)
            if (id in existing) continue
            existing += id
            add(session, secret, p.credentialId, p.rpId, p.rpName, p.userId, p.userName, p.userDisplayName, p.alg, p.createdAt, p.label, p.backupEligible,
                // What came from a backup file is in one; what came from another app isn't.
                prfUsed = p.prfUsed, backedUp = fromBackup, rejectedAt = p.rejectedAt, markExistingOld = false)
            imported++
            val account = p.rpId to B64.encode(p.userId)
            if (account in accountsBefore) joined[account] = p.rpId to p.userId
        } finally {
            secret.wipe()
        }
    }
    joined.values.forEach { (rpId, userId) -> markOlderPasskeys(rpId, userId) }
    return ImportResult(imported, items.size - imported)
}
