# Architecture and design decisions

PasskeyChest is a passkey-only credential provider for Android 14+. This document explains how
it is put together and why each choice was made. The security consequences are in
[SECURITY.md](SECURITY.md).

## Goals

The goals, in priority order:

1. Store **only passkeys**, and stay small enough to review.
2. **Works without Google Play Services.** Only using a passkey on another computer (the QR-code
   flow), receiving [signals from sites](#signals-from-sites) and
   [transfers between apps](#transfers-between-apps) need it, and the app neither bundles nor
   requires any Play Services library.
3. **Minimal network access**: only to verify callers (a site's Digital Asset Links file for
   native apps, its related-origins file for websites on another domain), when they ask for a
   passkey or send a signal about one, and, if the user opts in, to fetch site icons.
4. Keys protected by **StrongBox**, unusable while the device is locked, and every use gated by
   **biometric or device PIN**. Phones without StrongBox get a separate edition of the app that
   uses the TEE (see [SECURITY.md](SECURITY.md#editions)).
5. Work as the system **default credential provider**, so browsers and apps can use it.
6. Support **PRF** (for apps that derive encryption keys from passkeys) and **ML-DSA**
   (post-quantum signatures).
7. **Manual, encrypted, portable backups** with a generated passphrase.

## Platform integration

```
Browser / app ──► Android Credential Manager (framework, API 34+) ──► ChestProviderService
                                                                         │  "begin" calls: list only, no UI
                                                                         ▼
                                                     ProviderActivity (user picked PasskeyChest)
                                                         caller check → BiometricPrompt → sign → JSON back
```

- **Why Android 14 (minSdk 34):** it is the first release where third-party providers plug into
  the framework's `CredentialProviderService` without Play Services. Jetpack `androidx.credentials`
  only wraps the framework API.
- **Two phases:** the framework first calls `onBeginCreate/GetCredentialRequest` with no UI and
  a short time budget. Here the app only reads metadata and returns entries holding
  `PendingIntent`s. Secrets are touched only in `ProviderActivity`, after the user picks an entry
  and authenticates.
- **Capability declaration:** `res/xml/provider.xml` declares
  `androidx.credentials.TYPE_PUBLIC_KEY_CREDENTIAL`. The framework matches this string exactly;
  the `android.credentials.*` spelling makes the framework silently skip the provider.
- **Chromium-based browsers** (Chrome, Vanadium, Brave) send passkeys to Play Services unless the
  user picks *Settings → Autofill services → Autofill using another service* and restarts the
  browser. The app cannot change this.
- **Hybrid / caBLE** (scanning a desktop QR code with the phone) is run by Play Services, which
  then forwards the request to the chosen provider. PasskeyChest needs no network for it, and it
  does not work on phones without Play Services. The computer's browser decides which algorithms
  reach the phone: Safari and Firefox on a Mac, and Safari on an iPhone, replace ML-DSA in the
  website's request with P-256, so post-quantum passkeys need Chrome on the computer. A website
  that accepts only ML-DSA then rejects the P-256 passkey created this way, which can never be used
  and can be deleted. Passkeys created in a browser on the phone itself are not affected.
- **QR button** (`hybrid/Hybrid.kt`, `ui/QrScannerScreen.kt`): because many camera apps don't read
  QR codes by default, the passkey list has a button that scans the code in the app (CameraX
  preview, ZXing decoding on the device) and sends it to Play Services with an explicit package,
  so no other app can receive it. Only `FIDO:/` followed by digits is accepted. The button is
  shown only when Play Services handles `FIDO:` links. Implementing the hybrid protocol itself
  (Bluetooth advert, tunnel server, Noise handshake) was ruled out: it is a large amount of
  security-critical code and would still depend on Google's or Apple's tunnel servers.

## Signals from sites

With the [WebAuthn signal methods](https://www.w3.org/TR/webauthn-3/#sctn-signal-methods) a site
tells authenticators what changed on its side. The rules are in `vault/Signals.kt`:

| Signal | Applies to | Effect |
|---|---|---|
| `signalUnknownCredential` | the passkey with that RP ID and credential ID | hidden |
| `signalAllAcceptedCredentials` | every passkey of that RP ID and user handle, "(old)" and secure-element ones included | hidden if not in the list, shown again if in it |
| `signalCurrentUserDetails` | every passkey of that RP ID and user handle | user name and display name updated |

- **Hidden, never deleted.** The standard allows removal but prefers hiding, so that a site's mistake
  can be undone. Here it also follows from the rule that a key is never deleted automatically,
  since it may still be needed. A hidden passkey (`PasskeyEntry.hidden`) isn't offered at sign-in and
  doesn't count for `excludeCredentials`, so the user can always register a new one. It is listed
  under "No longer accepted", can be deleted there, and stays in exports (see
  [BACKUPS.md](BACKUPS.md#exporting-rotating-and-importing)).
- **The user's choice wins.** After "Offer at sign-in again", further rejections don't hide the
  passkey until the site has listed it as accepted once. A site that signals at every sign-in would
  otherwise undo the choice at once.
- **Names:** a name the user gave stays. One the app made itself, "Alice (old)", follows the
  account's new name. A blank user name is ignored. Names from a signal are kept to one line, and
  characters that change the direction of text are dropped.
- **Nothing is written when nothing changes**, because sites may signal at every sign-in. The date of
  the last signal is saved at most once a day.
- **A notification for each change** (`provider/SignalNotifications.kt`): a passkey hidden, offered
  again, or its account renamed, also when only the user name changed, which the sign-in prompt
  shows. A signal that changes nothing posts nothing, and neither does a rejection of a passkey the
  user chose to keep offering. One notification per account and kind of change, so a later one
  replaces it. It pops up as a banner (a high-importance channel, which the user can lower in the
  notification settings). The notification permission is asked for once, from a card on the passkey
  list that says why, and only where Play Services is installed; after that, the notification
  settings are reached from **Settings → Updates from sites**. Tapping a notification opens that
  page.
- **A list of the last 7 days** on that page (`ui/SignalsScreen.kt`): each change a signal made,
  with its time, the site, and the browser or app that sent it, and for a browser the website when
  it isn't the site itself. It is kept in the vault with the passkeys (`SignalEvent`), so it is
  readable only in the unlocked app, and it is in no backup. A renamed account is one entry however
  many passkeys it has, with the user name before and after too when it changed along with the
  display name. Signals that change nothing, and those refused, aren't listed. An entry is
  dropped at the first vault write after 7 days, also when its passkey was deleted meanwhile, so a
  change that led to deleting a passkey stays visible.

**What must be in place.** Nothing needs turning on in the app, but signals arrive only when:

- **the site** sends them. Many don't.
- **the browser** passes them on. Google says Chrome does from version 144, and delivery to
  PasskeyChest was checked with Chrome on an Android 17 emulator. Brave was seen sending them;
  other Chromium-based browsers share the code but weren't checked. Firefox has no support.
- **Google Play Services** delivers them. Without it, none arrive. On **GrapheneOS** none arrive
  either, even with sandboxed Google Play: it isn't allowed to see which passkey providers are
  enabled (checked in December 2026).

A signal can also be lost, and the standard expects sites to repeat them. Play Services limits how
often signals may be sent: in testing (December 2026) it often accepted only one in about two
minutes. And while the phone is locked the vault can't be read, so a signal arriving then is
dropped. The **Updates from sites** row in Settings shows when the last one about a passkey kept
here arrived. If none arrive, everything else works as usual, and old passkeys can be deleted by
hand.

**Delivery.** Android's framework has no callback for signals. The browser hands them to Google Play
Services, which binds to a service of each enabled provider, named by `<events-service>` in
`res/xml/provider.xml`. Google's library for receiving them (`providerevents-play-services`) depends
on closed-source Play Services libraries, so `provider/SignalService.kt` and `SignalParcel.kt`
implement the receiving side themselves:

- The interface name, the request types and the JSON are public, in Google's reference and Jetpack's
  sources. The binary layout is Play Services' "safe parcel", known from microG's open source. The
  reader is written from that format: no microG or Google code is included. The call's number
  isn't documented, so a signal is recognised by its contents instead.
- Play Services puts the application ID in front of the class name in `provider.xml`. The TEE edition
  and the debug builds have IDs of their own, so each has a one-line subclass under that name
  (`src/teeRelease`, `src/teeDebug`, `src/strongboxDebug`).
- The same channel carries requests to create a passkey without asking the user. The app ignores
  them: it creates none without a biometric or PIN.
- Play Services may unbind at once, so the work runs on a process-wide coroutine that holds the
  process (`IdleExit.keepingProcess`).

Because part of this is undocumented, a Play Services update could stop delivery without notice.
Everything else would go on working. Who may send a signal is in
[SECURITY.md](SECURITY.md#signals-from-sites).

## Transfers between apps

Passkeys can be imported from, and exported to, another password manager on the same phone. Google
Play Services connects the two apps, which Google calls Credential Transfer. The data is in the FIDO Alliance's
[Credential Exchange Format](https://fidoalliance.org/specs/cx/cxf-v1.0-errata-20260309.html) 1.0
(CXF). The code is in `transfer/`.

- **Import:** the app asks Play Services for its screen, where the user picks an app. That app
  asks for the user's consent and writes the data to an address of `IncomingProvider`, a pipe that ends in
  memory (`IncomingTransfer`). `CxfReader` takes the passkeys out, the user sees the list, and after the
  fingerprint or PIN `Vault.importAll` adds them by the same rules as a backup, except that they
  don't count as backed up.
- **Export:** always started in the other app. Once allowed in Settings (`ExportOffer`), Play
  Services lists PasskeyChest and starts `ExportActivity`, which shows who asks and which passkeys
  to send. `CxfWriter` writes the chosen ones. Nothing here is deleted, hidden or marked as moved,
  because Android doesn't say whether the other app kept them.
- **What is ticked at first:** everything that can be sent, with a warning where the other app may drop
  something (`ExportChoice`). Passkeys the site rejected, and those registered as not eligible for
  backup, start unticked. Passkeys in the secure element can't be sent.
- **Keys** travel as PKCS#8 (`TransferKeys`): ML-DSA as its seed, which not every app reads. An
  Ed25519 passkey comes in as EdDSA (-8), because PKCS#8 doesn't say which identifier the site
  uses. P-256, P-384, RSA-3072, Ed25519 and ML-DSA can be imported.
- **PRF** keys are included (`hmacCredentials`), and give the same output after a transfer. CXF
  also requires a key for sign-ins without user verification, which this app never does; a fixed
  one is derived for it. Only the unit tests cover PRF so far: no other app that transfers it
  could be tried.
- **`backupEligible`** isn't part of CXF. An imported passkey gets it, since the other app could copy it.
- **No files and no CXP.** An unencrypted file would be easy to leave behind, and backups already
  cover files. CXP, the protocol for encrypted transfers between providers, isn't supported.

**Tried** in January 2027 with Bitwarden 2026.12.0 on a Pixel 7a with GrapheneOS and sandboxed
Google Play. Other password managers weren't tried.

**Talking to Play Services.** Google's library for this (`providerevents-play-services`) depends on
closed-source Play Services libraries, so `PlayServicesTransfer.kt` makes the calls itself:

- The names of the extras, the intent action and the request come from Jetpack's open sources, and the
  way to reach a Play Services interface and its "safe parcel" layout (`util/SafeParcel.kt`) from microG's.
  Testing against Play Services settled the rest. No microG or Google code is included.
- Before an app is listed as a source, Play Services runs a small WebAssembly program that the app
  registered, the matcher. Google's has no published source, so the app has its own
  (`matcher/matcher.c`, see [BUILDING.md](BUILDING.md#the-matcher)). It is given the app's name and
  icon, and nothing about passkeys.
- The number of the call that removes a registration isn't known. Turning exporting off disables
  `ExportActivity` and registers empty data, for which the matcher lists nothing. While exporting
  is allowed, the registration is renewed once a day and after an update of the app, when the app is opened.

Because this is undocumented, a Play Services update could break it. The app then says that
transfers aren't available, and everything else goes on working.

## Key hierarchy and storage

```
StrongBox AES-256-GCM "meta" key   unlocked-device-required, no per-use auth
  └─ wraps metaDek (software AES-256)
       └─ encrypts the vault body: RP IDs, user names, labels, timestamps, sealed secrets
StrongBox AES-256-GCM "auth" key   unlocked-device-required, biometric/PIN per operation (timeout 0)
  └─ wraps secretDek (software AES-256)
       └─ seals each passkey's private key + PRF key (AAD = credential ID) and the backup passphrase
StrongBox ECDSA P-256 key + HMAC-SHA-256 key, one pair per secure-element passkey
                                   unlocked-device-required, biometric/PIN per operation (timeout 0)
  └─ are the passkey's private key and PRF key: they sign and compute inside StrongBox, never exported
```

Why it is shaped this way:

- **Why two keys:** the framework asks for the list of passkeys without any UI, so metadata
  must be readable without a prompt. Private material must not be. One key per trust level gives
  each the right Keystore policy.
- **Why envelope keys (DEKs):** StrongBox is a separate secure element. It is slow and handles
  small buffers. Wrapping a 32-byte data key keeps each operation to a single StrongBox call,
  however large the vault grows (ML-DSA keys are kilobytes).
- **Why passkey keys are not generated inside StrongBox by default:** keys that never leave the
  chip can never be backed up, and portable backups are a goal. Keys are therefore generated in
  software and sealed immediately. The trade-off is in [SECURITY.md](SECURITY.md#key-exposure-during-use).
- **Secure-element passkeys:** the user can instead have a passkey's keys generated in StrongBox
  (`HardwareKeys.generatePasskey`), for all new passkeys or by choice at each registration
  (`StorageMode`, Settings → Advanced → Passkey storage). The vault then holds only that passkey's
  metadata, marked `hardware`. `ProviderActivity` passes a `Signature` on the key to
  `BiometricPrompt` and the chip signs; the vault's secret key is not unwrapped. At registration
  the approval is bound to a first signature with the new key, which is discarded; a cancelled or
  failed registration deletes the key. StrongBox signs only with P-256 here, so the site must
  accept ES256; where it doesn't, `StoragePlan` refuses and says why, or in "ask every time"
  mode offers the vault or cancelling. These
  passkeys report BE=0 and BS=0, are skipped by export, and their keys are deleted with the
  passkey. Their PRF key is an HMAC-SHA-256 key in StrongBox with the same per-use
  authentication: when a creation or sign-in asks for PRF output, `ProviderActivity` shows one more prompt
  for each output, bound to that `Mac` operation, and the chip computes it over the PRF salt.
  The reasons are in [SECURITY.md](SECURITY.md#passkeys-kept-in-the-secure-element).
- **Why timeout 0 + CryptoObject:** the Keystore authorizes exactly the cipher passed to
  `BiometricPrompt`, so no "authenticated for N seconds" window exists that another code path could
  reuse.
- **`setInvalidatedByBiometricEnrollment(false)`:** the key also accepts the device PIN. Anyone
  able to enroll a fingerprint already knows the PIN, so invalidating the key on enrollment would
  only destroy passkeys without adding protection.
- **Storage:** one JSON file in `noBackupFilesDir`, written atomically (`AtomicFile`). Android
  cloud backup and device transfer are disabled. Hardware keys don't migrate, so a copied file
  would be useless anyway.

## WebAuthn implementation

The app acts as both WebAuthn **client and authenticator**: it parses the RP's JSON request,
builds authenticator data and responses, and returns the JSON the browser or app forwards.

- **Caller identity:** see [SECURITY.md](SECURITY.md#caller-and-origin-verification). One
  `Caller.mayUse(rpId)` check runs both when listing passkeys and before signing. For browsers it
  compares the RP ID with the vouched origin (offline); only if that fails does it fetch the
  site's related-origins file (`RelatedOrigins.kt`, WebAuthn Level 3): the origin must be listed
  exactly, at most 5 distinct sites count (by name without public suffix, using Guava's bundled
  public suffix list), and the file must be served as JSON. For apps it does a Digital Asset Links
  lookup (`AssetLinks.kt`): HTTPS only, no redirects, 5 s timeouts, a 512 KiB cap, one level of
  `include`, results cached for an hour (failures for a minute). Both fetches share one HTTPS
  helper (`WellKnown.kt`) and fail closed. Because of these network calls,
  listing runs on a background coroutine, not the binder thread.
- **Algorithm choice:** among the algorithms the RP offers, the app picks the first in the
  user's order. An RP that lists none offers ES256 and RS256, as the WebAuthn spec defines. The default has three tiers: post-quantum (ML-DSA, strongest first: COSE -50,
  -49, -48); then classical, for sites not yet on post-quantum (ES384, -35, then RS256 with a
  3072-bit key, -257); then legacy, for broad compatibility (ES256, -7, then Ed25519, -8
  `EdDSA` or -19). The user can reorder all of them freely; the settings screen shows each
  algorithm's tier as a badge. Secure-element passkeys are always P-256. The order follows the
  December 2026 disclosures that AI models had found weaknesses in some elliptic-curve
  cryptography (see SECURITY.md):
  - ML-DSA first: the disclosures say NIST's post-quantum standards are not affected.
  - ES384 next: the NSA's advisory keeps P-384 and P-521 and flags other elliptic curves,
    EdDSA included, for replacement. On a site that offers ES384 and RS256 it is also the lighter
    choice: a public key and signatures of 96 bytes each against 384, and instant key
    generation against a second or more.
  - RS256 with a 3072-bit key next: RSA rests on a different problem from elliptic curves, no
    weakness in it has been confirmed, and the NSA's advisory still accepts RSA-3072. Far more
    sites accept it than ES384 (most offer RS256 next to ES256), so most vault passkeys get it
    today: the key takes a second or more to generate, and the choice sets the passkey apart
    from mainstream providers.
  - ES256 and Ed25519 last: they are the 128-bit-security curves the advisory flags for replacement,
    kept because nearly every site accepts ES256. ES256 comes before Ed25519 because it is
    what mainstream providers pick.
- **Libraries, not hand-rolled crypto:** platform JCA/Conscrypt for AES-GCM, ECDSA, RSA, SHA-256
  and HMAC. BouncyCastle's lightweight API for ML-DSA (FIPS 204), Ed25519 and Argon2id. PeterO CBOR
  in CTAP2 canonical mode for COSE keys and attestation objects. Jetpack's
  `CallingAppInfo.getOrigin` for the privileged-browser check.
- **Key formats:** ES256, ES384 and RS256 private keys are PKCS#8; Ed25519 keys are the 32-byte RFC 8032 key;
  ML-DSA keys are the 32-byte FIPS 204 seed. ML-DSA public keys use the COSE `AKP` key type with
  algorithm IDs -48/-49/-50. RS256 public keys use the COSE `RSA` key type (modulus and
  exponent 65537), and signatures are RSASSA-PKCS1-v1_5 with SHA-256.
- **PRF:** each passkey gets a random 32-byte PRF key. Outputs are
  `HMAC-SHA-256(prfKey, SHA-256("WebAuthn PRF" || 0x00 || input))`, the WebAuthn PRF salt
  derivation on top of CTAP2 `hmac-secret`-style evaluation. `eval` is supported at creation and
  at sign-in, `evalByCredential` at sign-in, both checked against WebAuthn's rules before any
  prompt. When a site receives PRF output, the passkey is
  marked `prfUsed`, and its details say it's used for encryption.
- **Response properties:**

  | Property | Value | Why |
  |---|---|---|
  | UP, UV flags | always set | every operation requires biometric/PIN |
  | BE flag | set on new vault passkeys | they can be exported (secure-element passkeys: off) |
  | BS flag | set once the passkey is in a backup file | never at registration; see SECURITY.md |
  | AAGUID | all zeros | spec value for "not identified", shared by many authenticators |
  | Credential ID | 16 random bytes | the length Google Password Manager and Bitwarden use |
  | Attestation | `none` | there is no attestation key; claiming one would be meaningless |
  | Signature counter | 0 | standard for syncable passkeys; counters break after a restore |
  | Transports | `internal`, `hybrid` | hybrid works through Play Services |
  | Attachment | `platform` | the passkey lives on this phone |
  | `credProps` | `rk: true` when asked | every passkey is discoverable, so it can be offered without the site sending its ID |

  Each passkey stores the BE value it was created with and always reports that value, because
  relying parties may reject a passkey whose BE flag changes. Passkeys from builds without
  backups report it off. BS may change: it is set from the first sign-in after an export that
  included the passkey has been written, or after the passkey was restored from a backup.

## Backups

- **Format:** JSON with an Argon2id key (64 MiB, 3 passes) and AES-256-GCM. Every header field is
  bound as associated data, and import rejects KDF parameters outside safe bounds. The full spec
  is in [BACKUPS.md](BACKUPS.md#file-format).
- **Passphrase:** 10 words from the EFF large Diceware list, or in Italian from a 7776-word
  sample of paroleitaliane (see [DEPENDENCIES.md](DEPENDENCIES.md)), ~129 bits of entropy either way. It is shown
  once, and the user must type it back before it is stored. The stored copy is sealed under the
  auth-bound key, so every export still needs biometric/PIN. Rotation affects future exports only.
- **Why a stored passphrase:** the goal is to ask once, then export silently. The
  passphrase is never shown again, so a shoulder-surfer at export time learns nothing.
- **Import only adds:** it skips credential IDs already present and imports everything else. It
  never deletes or replaces a passkey. When it adds a passkey to an account (RP ID + user handle)
  that already had one on the device, the most recently created passkey of that account is left
  as it is and the others are marked "(old)". Accounts new to the device keep the names from
  the backup.
- **Creating never overwrites either:** when a site registers a new passkey for an account that
  already has one here (it didn't list it in `excludeCredentials`), the prompt says so and the
  existing passkey is kept with "(old)" added to its name. It still works and is never deleted
  automatically, because its private key or PRF key may still be needed: the site may reject the
  new passkey, or hold data encrypted with the old PRF output. This departs from the WebAuthn
  rule of one discoverable credential per account, in favour of never losing a key.

## UI

Jetpack Compose with Material 3, in one of two looks: a wooden chest (the default), or Material with
colours from the wallpaper. `MainActivity` shows the list of passkeys (with a details dialog for
renaming and deleting, and for offering a rejected passkey again; those come last, under their own
heading, on weathered planks in the wooden look and as outlined tiles with grey pictures in
Material), a dismissable card warning not to remove the screen lock, the QR scanner, and the
settings behind the cog: backups, appearance, site icons, the system provider settings, the date of
the last signal from a site and whether its notifications are off (which opens the page listing what
signals changed in the last 7 days), passkey storage, algorithm priority, and an About section with
the version and edition (linking to the source code on GitHub) and credits. `ProviderActivity` is
translucent, and the user sees only the system biometric prompt from it, preceded in "ask every
time" mode by a dialog asking where to keep the new passkey, or replaced in "secure element only"
mode by one saying why none was created. These dialogs are Material in both looks, because they
appear over the browser or app that asked.

**Languages:** English (default) and Italian. Text lives in `res/values/strings_*.xml` with
translations in `res/values-it/`, one file per area (`main_`, `settings_`, `provider_` names).
Android picks the language from the phone's, or from the per-app language setting, which
`res/xml/locales_config.xml` enables. Both activities apply that choice themselves when created
(`followAppLanguage`), because Android can bring a screen back in its old language when the
setting changed while the app wasn't running. Dates and relative times use the language of the
resources (`main_locale_tag`), so a phone in a language the app lacks gets English throughout.
Not translated: algorithm names and error texts sent to websites and apps, which show their own.
The "(old)" mark is saved in a passkey's name in the language the app had when it was added
("(vecchia)" in Italian); a name already ending in either isn't marked again. Backup passphrases use an Italian word list
when the app is in Italian.

Site icons (`SiteIcons.kt`, opt-in) are fetched on a process-wide background coroutine right
after `ProviderActivity` stores a new passkey, so registration never waits for the network, and
for every restored site without an icon after a backup import (four at a time, the list
refreshing as each arrives). The
fetcher reads `<link rel="icon">` and `apple-touch-icon` entries from the site's home page
(preferring the smallest size of at least 96 px; SVG skipped), then falls back to
`/favicon.ico`. The image is decoded with `BitmapFactory` and re-encoded as a 128×128 PNG. Icons
live in the vault body keyed by RP ID and are dropped when a site's last passkey is deleted. The
list shows them on a white disc; `ChestProviderService` passes them to the system picker.

`MainActivity` has an app lock: a `BiometricPrompt` without a `CryptoObject` (biometric or device
credential), shown automatically when the app comes to the foreground. The unlocked state lives in
memory and resets in `onStop`. The exceptions are configuration changes and the app's own
intents (document pickers, provider settings), which set a one-shot "away on purpose" flag. See
[SECURITY.md](SECURITY.md#app-lock) for what it does and doesn't protect.

`IdleExit` ends the process when nothing uses it, so secrets that can't be wiped don't stay in
memory (see [SECURITY.md](SECURITY.md#key-exposure-during-use)). `MainActivity` (while started, or
away on purpose), `ProviderActivity`, the bound `ChestProviderService`, backup operations, icon
fetches and signals being applied each hold the process. The bound `SignalService` doesn't: any app
can bind to it. It exits 2 s after the last hold is released, and 1.5 s after `ACTION_SCREEN_OFF`
regardless of holds. Vault writes go through `AtomicFile`, so an exit can't leave a half-written
vault. The new-passphrase dialog keeps the screen on for up to 5 minutes, because its words don't
survive the exit; after that the phone's own screen timeout applies.

## Build and CI

- compileSdk 37.1, targetSdk 37. Tool versions are listed in [DEPENDENCIES.md](DEPENDENCIES.md).
- `ACCESS_NETWORK_STATE` and `USE_FINGERPRINT` are stripped from the merged manifest. `INTERNET`
  is declared only for the Digital Asset Links and related-origins fetches and the optional site
  icons.
- Two product flavors, `strongbox` and `tee`, build the two editions (see
  [BUILDING.md](BUILDING.md)). Apart from the application ID, and the signal receiver's class name
  that follows from it, they differ in three things only: `Edition.kt`, the one constant
  that says where the edition's keys must be, StrongBox or the TEE, which `HardwareKeys` reads;
  the `strongbox_keystore` requirement, which the `tee` flavor's manifest turns off; and the
  strings that name the secure element, which the `tee` flavor replaces (`src/tee/res`).
- The `Build APK` workflow is manual (`workflow_dispatch`), and its actions are pinned to commit
  SHAs. It also compiles the matcher and compares it with the one in the repository. Building, signing and publishing are separate jobs, so the signing key and the
  repository write token never meet the code a build runs. How to use it is in
  [BUILDING.md](BUILDING.md).
