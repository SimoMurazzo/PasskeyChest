package app.passkeychest.transfer

import app.passkeychest.crypto.PasskeyAlgorithm
import app.passkeychest.vault.PasskeyEntry

/** How a passkey is listed when another app asks for an export: whether it is ticked at first, and what to say about it. */
internal class ExportChoice(val entry: PasskeyEntry) {
    enum class Note {
        /** Its key can't leave the secure element, so it can't be chosen. */
        SecureElement,
        /** The site said it no longer accepts it. */
        Rejected,
        /** Registered as a passkey that stays on one device: the site may refuse it from elsewhere. */
        NotBackupEligible,
        /** Not P-256: other apps may drop it, some without saying so. */
        UncommonAlgorithm,
        /** A site may hold data encrypted with it, which needs its PRF key as well. */
        UsedForEncryption,
    }

    val notes: List<Note> = if (entry.hardware) listOf(Note.SecureElement) else buildList {
        if (entry.hidden) add(Note.Rejected)
        if (!entry.backupEligible) add(Note.NotBackupEligible)
        if (entry.alg != PasskeyAlgorithm.ES256) add(Note.UncommonAlgorithm)
        if (entry.prfUsed) add(Note.UsedForEncryption)
    }

    val possible: Boolean get() = !entry.hardware

    /** What another app may drop is still sent, with a warning; what the site would probably refuse is left to the user. */
    val tickedAtFirst: Boolean get() = possible && Note.Rejected !in notes && Note.NotBackupEligible !in notes
}
