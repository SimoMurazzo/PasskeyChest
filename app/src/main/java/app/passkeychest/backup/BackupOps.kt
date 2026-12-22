package app.passkeychest.backup

import app.passkeychest.util.B64
import app.passkeychest.vault.PasskeySecret
import app.passkeychest.vault.SecretSession
import app.passkeychest.vault.Vault

/** Decrypts every passkey for export. Requires an authorized [session]. */
fun Vault.exportAll(session: SecretSession): List<BackupPasskey> = passkeys().map { e ->
    val s = secretOf(e, session)
    BackupPasskey(e.credentialId, e.rpId, e.rpName, e.userId, e.userName, e.userDisplayName, e.alg, e.createdAt, s.privateKey, s.prfKey, e.label, e.backupEligible)
}

class ImportResult(val imported: Int, val skipped: Int)

/**
 * Adds passkeys from a backup. Skips credential IDs already present and accounts that had a
 * passkey here before the import, so an import never changes a passkey on this device. A backup
 * may hold several passkeys of one account (a current one and "(old)" ones): all are imported,
 * with the names they had.
 */
fun Vault.importAll(session: SecretSession, items: List<BackupPasskey>): ImportResult {
    val current = passkeys()
    val existing = current.map { it.idB64 }.toMutableSet()
    val accounts = current.map { it.rpId to B64.encode(it.userId) }.toSet()
    var imported = 0
    for (p in items) {
        val secret = PasskeySecret(p.privateKey, p.prfKey)
        try {
            val id = B64.encode(p.credentialId)
            val account = p.rpId to B64.encode(p.userId)
            if (id in existing || account in accounts) continue
            existing += id
            add(session, secret, p.credentialId, p.rpId, p.rpName, p.userId, p.userName, p.userDisplayName, p.alg, p.createdAt, p.label, p.backupEligible,
                markExistingOld = false)
            imported++
        } finally {
            secret.wipe()
        }
    }
    return ImportResult(imported, items.size - imported)
}
