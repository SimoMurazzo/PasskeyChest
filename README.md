# PasskeyChest

A minimal Android passkey provider. It stores only passkeys, keeps them under StrongBox-backed
encryption. Its only network access is fetching a site's Digital Asset Links file when a native
app (not a browser) asks for that site's passkey, a site's related-origins file when a website on
another domain asks for it, plus, if you turn it on, fetching a site's icon when you create a
passkey there.

<table>
  <tr>
    <td><img src="docs/screenshots/disclaimer.png" width="160" alt="First-launch notice"></td>
    <td><img src="docs/screenshots/home.png" width="160" alt="Passkey list"></td>
    <td><img src="docs/screenshots/details.png" width="160" alt="Passkey details"></td>
    <td><img src="docs/screenshots/settings.png" width="160" alt="Settings"></td>
    <td><img src="docs/screenshots/sheet.png" width="160" alt="System sheet when creating a passkey"></td>
  </tr>
  <tr>
    <td align="center">First launch</td>
    <td align="center">Passkeys</td>
    <td align="center">Passkey details</td>
    <td align="center">Settings</td>
    <td align="center">Creating a passkey</td>
  </tr>
</table>

Screenshots use made-up accounts on `example.com` sites. The atom marks a post-quantum passkey.

Design rationale: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md). Threat model and known
limitations: [docs/SECURITY.md](docs/SECURITY.md).

- Android 14+ (minSdk 34, targetSdk 37). Uses the framework Credential Manager through Jetpack
  `androidx.credentials`, so **Google Play Services is not required**.
- Requires **StrongBox** and a secure lock screen. The app refuses to run without them.
- Every passkey use, creation, export, import and deletion asks for a **Class 3 biometric, or the
  device PIN/pattern/password**. The prompt is bound to the StrongBox key operation
  (`CryptoObject`, timeout 0).
- **App lock:** opening the app asks for a biometric or the device PIN. The app locks again as soon
  as it leaves the foreground. The lock only hides the passkey list; the keys are protected as
  described below.
- Algorithms: **ES384**, **ES256**, **Ed25519** (COSE -8 `EdDSA` and -19) and **ML-DSA-44/65/87**
  (COSE -48/-49/-50, `AKP` keys). Among the algorithms the relying party (RP) offers, the app
  picks by default ML-DSA first (post-quantum), then ES384, then ES256 (what mainstream providers
  use), and Ed25519 only when none of those is offered. The order can be changed in settings.
- **PRF** extension (`prf.eval`, `prf.evalByCredential`, at creation and sign-in). It is computed
  like CTAP2 `hmac-secret`.
- Flags: UP and UV are always set. **BE and BS (backup eligible / backed up) are both set**, as
  synced providers report, so responses don't stand out. Backups are still manual exports.
  Passkeys created before this change keep both unset, since relying parties may reject a
  change in BE.
- Anti-fingerprinting: all-zero AAGUID ("authenticator not identified") and 16-byte credential
  IDs, the length Google Password Manager and Bitwarden use.
- Attestation `none` and `authenticatorAttachment: "platform"`. When the site asks for the
  `credProps` extension, the app answers `rk: true`: every passkey is a discoverable credential,
  so it can be offered without the site first sending its ID.

## Using it

1. Install the app, open it, tap **Open settings**, and enable PasskeyChest as a passkey provider
   (Settings → Passwords, passkeys & accounts).
2. **Chromium-based browsers** (Chrome, Vanadium, Brave, …) send passkeys to Google Play
   Services by default. In the browser, go to **Settings → Autofill services**, select **Autofill
   using another service**, then fully restart the browser.
3. Go to <https://webauthn.io>, register, then authenticate. Use the advanced settings there to
   test PRF and user verification.
4. Optional: **Settings (cog) → Fetch site icons** (off by default). When on, creating a passkey also fetches
   that site's icon, shown in the list and in the system passkey picker. Sites without an icon,
   and passkeys created while the setting was off or imported from a backup, keep the coloured
   letter. Turning it off stops fetching; icons already fetched stay.

## How data is protected

```
StrongBox AES-256-GCM "meta" key   (unlocked-device-required, no per-use auth)
  └─ wraps metaDek ─ encrypts vault body: site, user name, timestamps, sealed secrets
StrongBox AES-256-GCM "auth" key   (unlocked-device-required, biometric/PIN for EVERY use)
  └─ wraps secretDek ─ encrypts each private key + PRF key, and the backup passphrase
```

The system lists passkeys without showing any UI, so metadata needs only an unlocked device.
Private material always needs a fresh authentication. Envelope keys keep StrongBox work to a
single 32-byte unwrap per operation. The vault is a single file in `noBackupFilesDir`, and
Android backup and device transfer are disabled.

Removing the screen lock permanently invalidates the StrongBox keys. The app then offers to erase
the vault, and you restore from a backup.

### Cryptography libraries

- Platform JCA/Conscrypt + Android Keystore: AES-GCM, ECDSA P-256 and P-384, SHA-256, SHA-384, HMAC.
- BouncyCastle (`bcprov-jdk18on`, lightweight API): ML-DSA (FIPS 204) and Argon2id.
- PeterO CBOR (CTAP2 canonical encoding): COSE keys and attestation objects.
- Jetpack `androidx.credentials`: the provider protocol and checks on privileged browsers.

## Callers and origins

- **Browsers** pass the web origin. The app accepts it only if the browser's package and signing
  certificate are on Google's public privileged-apps list. A snapshot is bundled in
  [`res/raw/privileged_browsers.json`](app/src/main/res/raw/privileged_browsers.json) so no
  browser checks need no network. Refresh it now and then from
  `https://www.gstatic.com/gpm-passkeys-privileged-apps/apps.json`. The app also checks that the
  RP ID matches the origin, or, for a site that spans several domains, that the site's
  `https://<rp-id>/.well-known/webauthn` file lists the origin (Related Origin Requests). The
  browser already performs both checks before calling the app; the app repeats them as a second
  layer, because it can't see whether the browser did, and a buggy or compromised browser on the
  list would otherwise be the only safeguard.
- **Native apps** get the origin `android:apk-key-hash:<sha256 of signing cert>`. Before
  listing or using a passkey, the app fetches `https://<rp-id>/.well-known/assetlinks.json` and
  requires it to grant `delegate_permission/common.get_login_creds` to that package and signing
  certificate. It fails closed: when offline or unlisted, the request is refused. See
  [SECURITY.md](docs/SECURITY.md#native-android-apps-digital-asset-links).
- **Cross-device (QR / caBLE)**: on the phone, Play Services runs the hybrid transport and
  forwards the request to the selected provider. PasskeyChest needs no network for this. Without
  Play Services, only same-device sign-in works.
- **QR button**: when Play Services is installed, a QR button on the passkey list opens a scanner
  for the code a computer shows when a website offers to use a phone for a passkey, to sign in or
  to create one. PasskeyChest only reads the code (on the device, with ZXing) and hands codes
  starting with `FIDO:/` to Play Services; nothing else is accepted. The camera permission is
  asked the first time the button is used, and the camera runs only on that screen.

## Backups

- On your first **Export**, the app generates a 10-word Diceware passphrase from the EFF large
  wordlist (~129 bits of entropy) and shows it once. You must type it back before the app stores
  it under the auth-bound key. Later exports reuse it silently and never show it again.
- **Rotate passphrase** generates and confirms a new passphrase for future backups. Older backup
  files keep their old passphrase.
- **Import** asks for the passphrase of that file. It only ever adds: it skips passkeys already
  present and never deletes or replaces one. If it adds a passkey to an account that already has
  one on this device, the most recently created stays as it is and the others get "(old)" added
  to their names.
- Creating a second passkey for an account never deletes the first: it is kept with "(old)" added
  to its name, until you delete it yourself.

File format (JSON):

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
alg, createdAt, privateKey, prfKey}]}`. `privateKey` is PKCS#8 for ES256 and ES384, the 32-byte RFC 8032
private key for Ed25519, and the 32-byte seed for ML-DSA.

## Dependencies

All from Google Maven or Maven Central; versions are pinned in
[`gradle/libs.versions.toml`](gradle/libs.versions.toml).
The app credits them, with their full license texts, under **Settings → Credits**
([`CreditsScreen.kt`](app/src/main/java/app/passkeychest/ui/CreditsScreen.kt)); add an entry there
when a new runtime dependency arrives.

**Runtime (shipped in the APK)**

| Library | Version | Used for |
|---|---|---|
| `androidx.credentials:credentials` | 1.6.0 | Credential provider API, request/response types, privileged-browser origin check (`CallingAppInfo.getOrigin`) |
| `org.bouncycastle:bcprov-jdk18on` | 1.87 | ML-DSA (FIPS 204), Ed25519 (RFC 8032), Argon2id; lightweight API only, no JCA provider registered |
| `com.google.zxing:core` | 3.6.0 | Reading the passkey QR code from camera frames |
| `androidx.camera:camera-camera2`, `camera-lifecycle`, `camera-view` | 1.7.0 | Camera preview and frames for the QR scanner; pulls in Guava, Dagger and annotation libraries |
| `com.upokecenter:cbor` | 4.5.6 | CBOR in CTAP2 canonical form (COSE keys, attestation objects); pulls in `com.github.peteroupc:numbers` 1.8.2 and `datautilities` 1.1.0 |
| `androidx.compose:compose-bom` | 2026.12.00 | Pins Compose: `ui` 1.13.1, `material3` 1.5.0 |
| `androidx.activity:activity-compose` | 1.13.0 | Compose host activity, activity-result launchers (file picker) |
| `androidx.lifecycle:lifecycle-runtime-compose` | 2.11.1 | Lifecycle-aware refresh when the app resumes |
| `androidx.core:core-ktx` | 1.19.1 | Kotlin extensions for Android APIs |
| `org.jetbrains.kotlin:kotlin-stdlib` | 2.5.0 | Kotlin standard library |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | 1.9.0 (transitive) | Background work and awaiting the biometric prompt |

Platform APIs (no extra dependency): Android Keystore/StrongBox, `BiometricPrompt`, JCA/Conscrypt
(AES-GCM, ECDSA P-256 and P-384, SHA-256, SHA-384, HMAC), `org.json`.

**Bundled data**

| File | Source | Used for |
|---|---|---|
| `res/raw/eff_large_wordlist.txt` | [EFF large Diceware wordlist](https://www.eff.org/dice) (7776 words) | Backup passphrases |
| `res/raw/privileged_browsers.json` | [Google's privileged-apps list](https://www.gstatic.com/gpm-passkeys-privileged-apps/apps.json) | Which browsers may vouch for a web origin |

**Test only:** `junit:junit` 4.13.2, `org.json:json` 20261213 (JVM stand-in for Android's `org.json`).

**Build:** Android Gradle Plugin 9.5.3, Kotlin Compose compiler plugin 2.5.0, Gradle 9.9.4
(wrapper verified by SHA-256).

## Building

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

The **Build APK** GitHub workflow (`workflow_dispatch`) runs the tests and uploads the debug and
release APKs as artifacts. The release APK is unsigned unless you add these repository secrets:
`SIGNING_KEYSTORE_BASE64`, `SIGNING_KEYSTORE_PASSWORD`, `SIGNING_KEY_ALIAS`,
`SIGNING_KEY_PASSWORD`. The debug APK installs as `app.passkeychest.debug`.

Tick **Publish a GitHub release** when running it to also publish the signed APK as a release
tagged `v<versionName>`. It fails if the APK is unsigned or that release already exists, so bump
`versionCode` and `versionName` in `app/build.gradle.kts` before each release.

## License

[MIT](LICENSE). Bundled third-party data (the EFF wordlist and Google's privileged-browsers list)
and the libraries the app depends on stay under their own licenses, listed in
[LICENSE](LICENSE) and in the app under **Settings → Credits**.
