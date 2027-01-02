# Backups

How backups behave, and the backup file format. The design reasons are in
[ARCHITECTURE.md](ARCHITECTURE.md#backups) and the risks in
[SECURITY.md](SECURITY.md#operational-risks).

## Exporting, rotating and importing

- On your first **Export**, the app generates a 10-word Diceware passphrase from the EFF large
  wordlist, or from an Italian list of the same size when the app is in Italian (~129 bits of
  entropy either way), and shows it once. You must type it back before the app stores it under
  the auth-bound key. Later exports reuse it silently and never show it again.
- Passkeys kept in the secure element are not in any export: their keys can't leave it. Before
  writing anything, Export says how many passkeys the backup will hold and how many it can't
  include. With nothing it can include, it writes no file.
- Each passkey the export includes counts as backed up from then on: its sign-ins report the
  WebAuthn BS flag, and its details say "in a backup". This is recorded only once the file has
  been written.
- Passkeys listed under "No longer accepted" are exported too, and are listed there again after an
  import. One the user chose to offer again is exported without that mark. Versions of the app
  from before that list ignore the mark and offer them at sign-in. The list of what sites changed
  in the last 7 days is not exported.
- **Rotate passphrase** generates and confirms a new passphrase for future backups. Older backup
  files keep their old passphrase.
- **Import** asks for the passphrase of that file. It only ever adds: it skips passkeys already
  present and never deletes or replaces one. If it adds a passkey to an account that already has
  one on this device, the most recently created stays as it is and the others get "(old)" added
  to their names ("(vecchia)" when the app is in Italian). Imported passkeys count as backed up.
  A file whose keys have the wrong size or form is refused.
- Creating a second passkey for an account never deletes the first: it is kept with "(old)" added
  to its name, until you delete it yourself.

## Backup or transfer

A backup is the way to keep a copy, or to move to another phone. To move passkeys to or from
another password manager **on the same phone**, use a transfer instead (see
[ARCHITECTURE.md](ARCHITECTURE.md#transfers-between-apps)). The two differ:

| | Backup | Transfer |
|---|---|---|
| Result | an encrypted file | nothing is written to a file |
| Readable by | PasskeyChest | any password manager that takes part |
| Protection | your 10-word passphrase | none on the way: the other app receives the keys themselves |
| Needs | nothing else | Google Play Services |
| Carries | everything about a passkey | no names you gave yourself, except as the entry's title, and not whether a site rejected it |

Passkeys imported from another app don't count as backed up. Export a backup afterwards.

## File format

The file is JSON:

```json
{
  "format": "passkeychest-backup", "version": 1,
  "kdf": { "name": "argon2id", "salt": "<b64url>", "memoryKiB": 65536, "iterations": 3, "parallelism": 1 },
  "cipher": { "name": "AES-256-GCM", "nonce": "<b64url>" },
  "ciphertext": "<b64url>"
}
```

The key is Argon2id of the normalized passphrase: lower-case words joined by single spaces.
The associated data is
`passkeychest-backup|1|argon2id|<salt>|<m>|<t>|<p>|AES-256-GCM|<nonce>`.
The plaintext is `{"passkeys":[{credentialId, rpId, rpName, userId, userName, userDisplayName,
alg, createdAt, privateKey, prfKey, label?, backupEligible?, prfUsed?, rejectedAt?}]}`. `rejectedAt` is when the site said it no longer
accepts the passkey, in milliseconds since 1970, and is there only while the passkey is hidden for that
reason. `privateKey` is PKCS#8 for ES256, ES384 and RS256, the 32-byte RFC 8032
private key for Ed25519, and the 32-byte seed for ML-DSA.
