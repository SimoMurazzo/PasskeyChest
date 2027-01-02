# Security model and limitations

This document states what PasskeyChest protects against, what it doesn't, and the trade-offs
that were made on purpose. The design itself is in [ARCHITECTURE.md](ARCHITECTURE.md).

## What is protected

| Threat | Protection |
|---|---|
| Stolen or seized phone, locked | Both StrongBox keys require an unlocked device, so the vault can't be decrypted. |
| Phone unlocked, attacker without biometric/PIN | Private keys need a fresh biometric/PIN authorization bound to the exact StrongBox operation. The app lock hides the passkey list. |
| File-level copy of app data (backup tools, forensic image) | The vault is encrypted under non-exportable StrongBox keys. Cloud backup and device transfer are disabled. |
| Phishing website | Browser-vouched origin plus RP ID check (below). |
| Malicious app asking for another site's passkey | Digital Asset Links check (below). |
| Site or app hiding another site's passkeys | Signals pass the same caller checks, and can only hide, never delete ([below](#signals-from-sites)). |
| Network attacker | Connections are HTTPS only: the `assetlinks.json` and `.well-known/webauthn` fetches (no redirects; a tampered or failed fetch means refusal, never access) and, if enabled, site icons (below). |
| Lost phone | Encrypted backup with a high-entropy passphrase (not for passkeys kept in the secure element). |
| Code running in the app's process, or root | A passkey kept in the secure element can't be copied, only used with a fresh biometric/PIN. Other passkeys: see [Key exposure during use](#key-exposure-during-use). |

## Editions

The app is built in two editions from the same code. They are separate apps with separate data.

| | StrongBox edition (`app.passkeychest`) | TEE edition (`app.passkeychest.tee`) |
|---|---|---|
| Phone with StrongBox | Keys in StrongBox | Refuses to run |
| Phone without StrongBox | Refuses to run | Keys in the TEE |

Each edition keeps its keys in one place only, and says which other edition to install on a
phone it refuses. Everything in this document holds for both, with "StrongBox" and "secure
element" read as "the TEE" for the TEE edition. That edition's screens say "secure hardware"
where the StrongBox edition says "secure element", and its first-launch notice says that the
keys are in the TEE.

**What the TEE edition gives up.** StrongBox is a separate tamper-resistant chip with its own
processor and memory. The TEE is an isolated environment on the phone's main processor: keys
there are still non-exportable, unusable while the phone is locked, bound to a biometric or PIN
for each operation, and out of reach of Android, of root and of the app itself. But the TEE
shares hardware with everything else the phone runs, so it has a larger attack surface: flaws in
TEE software and side channels on the main processor have been used to extract TEE keys, and it
is not built to resist someone opening the phone. Against a well-equipped attacker who holds the
phone, a TEE key is weaker than a StrongBox key.

**What keeps the StrongBox edition as it is:**

- Where an edition's keys must be is one compile-time constant, and a test fails the build if
  it changes (see [ARCHITECTURE.md](ARCHITECTURE.md#build-and-ci)). The StrongBox edition's says
  StrongBox, so nothing in it accepts a key anywhere else.
- The StrongBox edition asks StrongBox for every key, and checks where each key is when it is
  created and again the first time it is loaded each time the app starts.
- The TEE edition can't stand in for it. On a phone that has StrongBox it refuses to run, opens
  no vault, creates no key and offers nothing in Android's passkey sheet. On a phone without
  StrongBox it makes the same checks of where each key is, and accepts only a TEE key, never a
  software one.
- The editions share no data or keys: Android gives each application ID its own storage and its
  own Keystore keys. Passkeys move between them only through an encrypted backup, like between
  two phones, and never those kept in secure hardware. A passkey restored into the TEE edition
  is protected by that phone's TEE from then on; the copy on the StrongBox phone is unchanged.

## Caller and origin verification

Every request arrives with `CallingAppInfo`: the calling package, its signing certificate and,
for browsers, a web origin.

### Browsers: phishing-resistant

1. A browser may only assert a web origin if its package name **and** signing certificate are on
   the privileged-apps list. The app bundles a snapshot of Google's public list
   ([`privileged_browsers.json`](../app/src/main/res/raw/privileged_browsers.json)) and checks it
   through Jetpack's `CallingAppInfo.getOrigin`.
2. The app checks that the RP ID equals the origin's host, or is a suffix of it on a label
   boundary, over HTTPS. A public suffix such as `co.uk` or `github.io` is refused as the RP ID
   of the sites under it, using the public suffix list bundled with Guava.
   If that fails, the site may still allow the origin as a **related origin**: the app fetches
   `https://<rp-id>/.well-known/webauthn` (HTTPS only, no redirects, served as JSON, 64 KiB cap,
   cached for an hour) and accepts the origin only if it is listed exactly, within the first 5
   distinct sites the file names. The browser checks this file as well, but the app can't see
   whether it did, so it checks again. A missing, unreachable or malformed file means refusal.
3. Both checks run when passkeys are **listed** and again when one is **used**. So `evil.example`
   cannot get a signature for `bank.example`, and cannot even make the bank's passkey appear in
   the picker.

A fake site therefore gets nothing. This is the same phishing resistance passkeys have
everywhere.

**The prompt names the requester.** A subdomain may use its parent site's passkeys, so when the
page asking isn't exactly the site the passkey belongs to (a subdomain, another port or a
related origin), the approval prompt shows "Requested by" with that page's address.

**PRF outputs go to whoever asked.** A PRF output is a reusable secret, and the same passkey
gives the same output to every website or app allowed to use it (the site, its subdomains, its
related sites, its linked apps). Every approval that releases one says so and, as for signatures,
names the requester when it isn't the site itself. With a vault passkey that is the sign-in or
creation prompt; with a secure-element passkey, the second prompt.

**Related origins:** a site that lists another domain in its file lets that domain use its
passkeys, so the file is trusted as published, like `assetlinks.json` below. The fetch happens
only for a site that has a matching passkey on this device (when listing) or that the user picked
(when creating or signing in), and only when the origin doesn't already match. It tells the site
that a related-origin request is being made, which the browser's own fetch already told it.

**Limitation:** the allowlist is a snapshot. A browser added to Google's list later is refused
(it fails closed) until the file is updated. Rotating a browser's signing key also needs an
update.

### Native Android apps: Digital Asset Links

When a non-browser app asks for a passkey, the only identity available is its package name and
signing certificate. The response carries the origin `android:apk-key-hash:<sha256 of that cert>`.
Before listing or using a passkey for an app, PasskeyChest checks **Digital Asset Links**, the
same check Google Password Manager and Bitwarden perform:

1. It fetches `https://<rp-id>/.well-known/assetlinks.json`: HTTPS only, no redirects, size- and
   time-limited, with at most one level of `include` files, also HTTPS.
2. The file must contain a statement with the relation
   `delegate_permission/common.get_login_creds` targeting `android_app` with the caller's exact
   package name, **and** list the SHA-256 fingerprint of every one of the app's signing
   certificates.
3. Otherwise the request is refused. This **fails closed**: when offline, on a fetch error or
   for an unlisted app, the app gets nothing, and its passkeys don't even appear in the picker.

A malicious app therefore cannot use your `bank.example` passkey, because the bank's file
doesn't list it. The relying party can still verify the `android:apk-key-hash` origin as a second
line of defence.

**What is signed:** a browser hashes its own client data and passes only the hash, so the app
signs that hash, after checking that it is 32 bytes long. This is accepted from verified browsers
only. For a native app the app builds the client data itself, with the `android:apk-key-hash`
origin, and ignores any hash the app supplies, so a linked app can't get a signature that claims
a web origin.

**Remaining limitations**

- **The site's file is trusted as published.** Anyone who controls the site's web server or TLS,
  or a CA that misissues a certificate for it, can list any app.
- **Native-app sign-in needs connectivity.** Offline, apps cannot use passkeys. Browsers are
  unaffected.
- **Results are cached for up to an hour.** A site that removes an app from its file takes up to
  an hour to take effect on this device.
- **Privacy:** the fetch tells the site's server that some app on this device is asking for its
  passkey, along with your IP address. The request carries no identifiers or cookies, and it
  happens only when you are signing in to that site from an app.

## Signals from sites

A site can tell the app that it no longer accepts a passkey, or that an account was renamed (see
[ARCHITECTURE.md](ARCHITECTURE.md#signals-from-sites)). A signal needs no approval from the user, so what it can do is
kept small: hide a passkey, show it again, or change the account name shown. It can't delete
anything or use a key, and its sender gets no answer.

**Who can send one:**

1. The receiving service is open to every app, because Google Play Services can't hold the
   permission that protects the main provider service. So it refuses every call not made by Play
   Services itself, checked by calling user ID, package name and signing certificate, before
   reading any of it. An app that binds to it doesn't keep PasskeyChest's process in memory.
2. Play Services says which browser or app sent the signal. That sender must pass the same checks as
   for a sign-in: a known browser whose website matches the RP ID (or is a related origin), or an
   app the site lists. The browser checks this too.
3. As when listing passkeys, the sender is checked only if a passkey matches, so an app can't make
   the phone contact a host it chooses.

**Remaining limitations**

- **Anyone who may use a site's passkeys may also hide them**: a subdomain, a related site, a linked
  app, or an attacker's script on any of them. Hiding all passkeys of an account needs its user
  handle, and hiding one needs its credential ID. The passkeys stay in the app and can be
  offered again with one tap.
- **An account name can be changed the same way**, for example to look like another account of the same
  site. The site itself is always shown and can't be changed, also in the notification that reports it.
- **Play Services is trusted** to name the sender correctly, as it is for sign-ins in browsers that
  go through it.
- **A site can find out that a passkey is here** when checking the sender needs the network. Its
  own app, or its website on a related domain, sends a signal about an account, and the request for
  `assetlinks.json` or `.well-known/webauthn` reaches the site only if a passkey of that account is
  kept here. No prompt is shown. A signal from the site's own website needs no request.
- **A signal can be lost**, so a passkey still offered isn't proof that the site accepts it.

## Transfers between apps

Passkeys can be imported from another password manager on the phone and exported to one (see
[ARCHITECTURE.md](ARCHITECTURE.md#transfers-between-apps)). The data stays on the phone but is **not
encrypted on the way**, and Google Play Services connects the two apps. Play Services must be
trusted for this, as it is for the QR code and signals.

| Risk | What is done about it |
|---|---|
| An app asks for an export to steal passkeys | Exporting is off until allowed in Settings. Each time, the screen shows the app's name and package name, warns if it isn't one of the phone's passkey apps, and lets the user choose. Sending needs the fingerprint or PIN, in a prompt that names the app |
| An app opens the export screen itself | Refused unless Android says Play Services started it, Play Services has Google's signing certificate, and the request carries a random ID that only Play Services was given |
| An app writes to PasskeyChest unasked | The receiving provider isn't open to other apps. Write access is given for one import, to a random address, and taken back afterwards. Nothing can be read from it |
| The other app sends harmful data | A small reader with limits on size, nesting, lengths and key types. Import only ever adds, and the user sees the list first |
| Someone plants a passkey of their own, so that the user signs in to the wrong account | The list shows the site and account of each passkey before anything is stored |
| The other app sends passwords too | Some send the whole account whatever was asked for. What isn't a passkey is skipped without being turned into text, which couldn't be wiped. The received bytes are overwritten after reading |

**Remaining limitations**

- **An exported passkey is only as safe as the other app.** Deleting it in PasskeyChest doesn't take
  it back; only the site can revoke it.
- **The other app may not keep everything.** It may drop passkeys with algorithms it doesn't know, or the
  key for PRF, without saying so, and Android doesn't tell PasskeyChest. Bitwarden 2026.12.0 was seen dropping
  ML-DSA passkeys silently. The export screen warns about such passkeys, and an export never
  deletes or changes anything here.
- **An imported passkey may have lost its PRF key.** If the other app doesn't send one, a new one is
  made: signing in works, but data a site encrypted with the passkey opens only with the other
  app. The app says how many passkeys this concerns.
- **The name of the app that an import came from** is shown as reported with the transfer. It is
  information, not proof.
- **Play Services learns** that PasskeyChest is installed and can export, and with which apps
  transfers are made. It isn't told which passkeys there are. The data itself goes from one app to
  the other through an address it hands over, which it could also open.

## What network requests reveal

Every request the app makes (`assetlinks.json`, `.well-known/webauthn` and, if enabled, site icons)
carries the same fixed User-Agent, `Dalvik/2.1.0 (Linux; U; Android 14; K Build/UP1A.231005.007)`:
Android's usual format with placeholder values, so it doesn't reveal the phone model, Android
version or build. The requests carry no cookies or identifiers. A site can still see the device's
IP address and that a non-browser client fetched the file right after the browser, so it may infer
that a passkey provider is checking it.

## Key exposure during use

By default, passkey private keys are **not** hardware-bound. StrongBox protects the keys that encrypt
them, so that backups are possible. During a sign-in, an export or an import, the decrypted key
material lives briefly in the app's memory and is wiped after use (best effort on the JVM). An
import decrypts the backup before it asks for your fingerprint or PIN, so the keys in that backup
stay in memory for as long as the prompt is open. Keys received from another app likewise stay
there while the list of them is shown.

Wiping only reaches the arrays the app owns. Strings (a backup's contents, the passphrase), copies
inside Android's crypto classes and what the garbage collector left behind can't be wiped, so the
app **ends its own process** when it is no longer in use: 2 seconds after its last screen, sign-in,
backup operation or icon fetch has finished, and 1.5 seconds after the screen turns off, whatever
is still running. A phone that is locked, or left on the home screen or in another app, therefore
has no PasskeyChest process to attach to or dump. Android starts the app again for the next
sign-in.

Ending the process returns its memory to the kernel, but most Android kernels zero memory when it
is handed out again, not when it is freed. Until the kernel reuses them, freed pages still hold
whatever the app couldn't wipe. Reading them needs kernel-level access (a kernel exploit) or a
physical attack on the RAM, not just root. Systems that zero memory when it is freed, such as
GrapheneOS, close that gap too. The process stays while the app's own file picker, the provider settings or the other app's screens
for an import are open, until you return or the screen turns off.

Consequence: an attacker with code execution **inside the app's process** at that moment, or
with root, could copy keys. A fully hardware-bound passkey could not be copied, only used while
the attacker is present. This is the inherent price of backups, and the same model as other
syncing or exportable passkey managers.

## Passkeys kept in the secure element

Optional (Settings → Advanced → Passkey storage): for every new passkey, or asked at each
registration. The private key is generated inside StrongBox, can't be exported, and is never
readable by the app or by Android. It only signs, and each signature needs its own biometric or
PIN authentication. The same holds for the passkey's PRF key. Nothing of either key is in the
app's memory during a sign-in, so the previous section doesn't apply to these passkeys.

What that costs:

- **No backup.** Export skips them and says how many. Losing or resetting the phone, removing the
  app or its data, or removing the screen lock destroys them for good. Make sure you have another
  way into those accounts.
- **P-256 only.** A site must accept ES256. Where it doesn't, nothing is substituted silently:
  "Secure element only" creates no passkey and tells the user why, and "Ask every time" offers
  the vault or cancelling. ES256 is not post-quantum, and it is among the curves the NSA flags
  for replacement (see "Elliptic curves at 128-bit security" below). StrongBox's only curve is
  P-256, and its RSA stops at 2048 bits.
- **PRF takes a second confirmation.** The passkey's PRF key is a second key in the secure
  element (HMAC-SHA-256), equally non-exportable, so PRF outputs are computed there and the key
  is never in the app's memory. The secure element authorizes one operation for each
  authentication, and a sign-in that asks for PRF output needs two: the signature, then the
  output. The app therefore prompts again, and that prompt says why and who asked. A request
  with two PRF inputs takes a prompt for each. The same holds at creation when the site gives
  PRF inputs there, so it has its key at once instead of asking for a sign-in right after. One
  authentication could cover both operations only with a key that stays usable for some seconds
  after any authentication, including unlocking the phone, without a prompt; these keys don't
  allow that. Data a site encrypted with these outputs is lost with the passkey, as it is in no
  backup.
- **Honest flags, which stand out.** They report BE=0 and BS=0 (not backup-eligible, not backed
  up), while vault passkeys report BE=1, so a site can tell the two kinds apart.
- **Metadata is unchanged.** The site, account name and dates are in the vault like any other
  passkey's.

## Elliptic curves at 128-bit security

On 2 December 2026 the NSA reported that AI companies had found weaknesses affecting some
cryptography in use, and its advisory (PP-26-4956) flags elliptic curves other than P-384 and
P-521, EdDSA included, for replacement, while still accepting P-384 and RSA-3072. On 5 December
Anthropic and OpenAI said their models had found weaknesses in "the underlying mathematics" of
some internet cryptography, not affecting NIST's post-quantum standards, without naming an
algorithm. Chrome and Edge stop trusting certificate authorities with P-256 keys on 15 March
2027. No attack has been published, and the affected algorithm has not been named officially.

For PasskeyChest this means:

- **P-256 (ES256) and Ed25519 are ranked last** by default, behind ML-DSA, P-384 and RSA-3072,
  and are used only where a site offers nothing else.
- **Secure-element passkeys are P-256**, StrongBox's only curve. Their key can't
  be read from the phone, but if the weakness proves practical, someone who has the public
  key, such as the site, could work toward the private key. Prefer vault passkeys on sites that offer
  ML-DSA, ES384 or RS256.
- **Existing passkeys keep their algorithm.** A passkey's algorithm is fixed when it is
  created; to move an account off P-256 or Ed25519, create a new passkey on the site (it gets
  the first algorithm the site offers) and delete the old one.

## Metadata visibility

RP IDs, user names, labels and timestamps can be decrypted without a biometric prompt while the
device is unlocked, because the system must list passkeys without UI. The same holds for the list
of what signals changed in the last 7 days, which names sites, accounts and the browser or app
that sent each signal. Other apps can't read
them, since the data is in app-private storage under a StrongBox key.

### App lock

Opening PasskeyChest requires a biometric or the device PIN, so someone holding your unlocked
phone can't browse the passkey list. The app locks whenever it leaves the foreground. It stays
unlocked for its own file pickers, the provider settings screen, screen rotation, and the other
app's screens during an import from it. While locked,
the screen doesn't read the vault and drops the loaded list from memory. The screen for an export to
another app asks for the unlock every time, and closes when you leave it.

The app lock is a UI gate, not a cryptographic one. It isn't bound to a key operation
(no `CryptoObject`), and the metadata key doesn't require authentication. So:

- Private keys don't depend on it. Each use still needs its own StrongBox-bound authorization.
- Metadata stays readable by the app's own code. The system's passkey picker still lists your
  accounts (site, user name, label) to any app or website that requests a sign-in, without
  authentication. Only passkeys for sites the caller may use are listed (see caller verification
  above).
- Binding metadata to authentication would mean authenticating before the picker can list
  accounts, which this design deliberately avoids.

## Notifications

With the user's permission, the app posts a notification when a signal from a site changes a
passkey (see [ARCHITECTURE.md](ARCHITECTURE.md#signals-from-sites)). It names the site and the
account. It is marked private, so the phone's lock screen setting decides what shows there: with
"hide sensitive content", only "A site updated one of your passkeys"; with "show all notification
content", the full text, site and account included, to anyone who picks up the locked phone. The
app doesn't override that setting: setting its channel's lock screen visibility had no effect in
testing on Android 17. Once the phone is unlocked the full text is in the notification shade. The
text is built in the app from fixed sentences: the site supplies at most the account names, as it
already does for the list.

## Camera (QR button)

The QR button on the passkey list asks for the camera permission the first time it is used. The
camera runs only while the scan screen is open; frames are decoded on the device by ZXing and are
never stored or sent. A scanned code is passed on only if it is a hybrid passkey code (`FIDO:/`
followed by digits), and only to Google Play Services, by explicit package name. Any other QR
code is refused, so the scanner can't be used to open links. Play Services then runs the
cross-device protocol; PasskeyChest itself makes no network connection for it.

## Site icons (optional)

Off by default. When turned on, creating a passkey makes the app fetch the site's home page
(`https://<rpId>/`) and the icon it declares, or `/favicon.ico`. Requests go straight to the site
(no third-party favicon service), over HTTPS only, with 5 s timeouts and 512 KiB caps, and happen
right after you registered on that site, so the site learns nothing it didn't already know.
Icons are stored inside the encrypted vault like other metadata, and aren't included in backups.
Restoring a backup while the setting is on fetches the icons of the restored sites again, four
sites at a time. Unlike the fetch at registration, this contacts each of those sites at a moment
you aren't using it, so each sees a request from your IP address then.

Remaining risks:

- **Image parsing:** the downloaded image is decoded by Android's image decoders inside the app
  process, which holds the vault keys' handles. A decoder bug triggered by a hostile image would
  run with the app's privileges. Dimensions are checked before decoding, and the result is
  re-encoded to a 128×128 PNG, so only pixels are stored and the picker never sees the original.
- **Network observers** see a connection to the site at registration time (they already saw the
  browser's own connection).
- **Redirects** are followed, HTTPS only, so an icon may come from another host the site points to
  (a CDN). It is only an image; it never affects which site a passkey belongs to.

## Deliberate trade-offs

- **BS (backed up) means "in a backup file".** Vault passkeys report BE=1, and BS=1 once an export
  that included them has been written, or once they were restored from a backup. Until then
  they report BS=0, so a site may suggest adding another sign-in method, which is right for a
  passkey that exists only on this phone. Registration always reports BS=0, and some sites only
  look at that. The app can't know whether a backup file still exists, so BS is never cleared.
- **Fingerprinting:** the all-zero AAGUID and 16-byte credential IDs are what mainstream
  providers use. Some signals remain:
  - At registration a vault passkey reports BE=1, BS=0. Synced providers usually report BS=1
    there, though BS=0 is also what they report before their first sync.
  - Choosing ML-DSA is rare, so it is identifying on the few sites that offer it.
  - By default ES384 and RSA-3072 are preferred over ES256. Mainstream providers pick ES256, so
    on most sites a vault passkey stands out. Moving P-256 above both in settings avoids this,
    at the cost of using a curve the NSA flags for replacement (see "Elliptic curves at 128-bit
    security").
  - A site can probe for supported algorithms by offering only one. Each probe shows a visible
    prompt and needs the user's consent.
  - Transports and extension outputs may differ from other providers.
- **Signature counter is always 0.** Relying parties can't detect a cloned passkey through the
  counter, which is standard for syncable passkeys.
- **Screenshots are allowed** (by request), so the backup passphrase dialog can be
  screenshotted. `FLAG_SECURE` is not used. Instead the app disables only its recent-apps
  snapshot (`setRecentsScreenshotEnabled(false)`), so Recents shows a blank card rather than the
  last unlocked screen. Other apps can't take screenshots of PasskeyChest either way; a
  screenshot needs the user's action or an accessibility service the user enabled.

## Operational risks

- **Removing the screen lock** permanently invalidates every StrongBox key, and every passkey on
  the device is lost. A card on the passkey list says so once there is a passkey, until it is
  dismissed. After it happens, the app offers to erase the vault, and recovery is from a backup,
  except for passkeys kept in the secure element, which are in none.
- **A vault that can't be opened** is not always lost. The app first offers to try again, and
  advises erasing only when the Keystore reports the keys as permanently invalid. Erasing says
  what can't be restored and needs the fingerprint or PIN, because it also destroys the
  secure-element passkeys.
- **Keys not released after a fingerprint unlock.** On some phones, Keystore keeps refusing the
  keys that need an unlocked device (`KEY_USER_NOT_AUTHENTICATED`) after the phone was unlocked
  with a fingerprint, until it is unlocked with the PIN, pattern or password. Nothing is lost.
  The app recognises this error only when Android's key system raises it, not from text a
  website or app could choose, and says what helps: on the vault card (with no erase button),
  in snackbars, in a dialog before a sign-in or registration fails, and as an entry in Android's
  passkey sheet in place of the passkeys.
- **Backup security** rests on the passphrase (~129 bits) and Argon2id. Where the backup file is
  stored is the user's choice. Anyone who has both the file and the passphrase has every passkey
  in it.
- **A lost passphrase** cannot be recovered. The app never shows it again after the first
  confirmation; rotating sets a new one for future exports only.
