# PasskeyChest

A minimal, skeuomorphic Android passkey provider. It stores only passkeys, protects them with
the phone's StrongBox secure element, and asks for your fingerprint or PIN every time one is
used.

<table>
  <tr>
    <td><img src="docs/screenshots/disclaimer.png" width="200" alt="First-launch notice"></td>
    <td><img src="docs/screenshots/home.png" width="200" alt="Passkey list"></td>
    <td><img src="docs/screenshots/details.png" width="200" alt="Passkey details"></td>
    <td><img src="docs/screenshots/settings.png" width="200" alt="Settings"></td>
  </tr>
  <tr>
    <td align="center">First launch</td>
    <td align="center">Passkeys</td>
    <td align="center">Passkey details</td>
    <td align="center">Settings</td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/storage.png" width="200" alt="Choosing where new passkeys are kept"></td>
    <td><img src="docs/screenshots/sheet.png" width="200" alt="System sheet when creating a passkey, in dark mode"></td>
    <td><img src="docs/screenshots/storage-choice.png" width="200" alt="Asked where to keep a new passkey, over the website, in dark mode"></td>
    <td><img src="docs/screenshots/qr.png" width="200" alt="Scanning a QR code to use a passkey on a computer"></td>
  </tr>
  <tr>
    <td align="center">Passkey storage</td>
    <td align="center">Creating a passkey</td>
    <td align="center">Where to keep it</td>
    <td align="center">Use on a computer</td>
  </tr>
</table>

Screenshots use made-up accounts on `example.com` sites. The atom marks a post-quantum passkey;
a chip marks one kept in the secure element.

## Features

- **Passkeys only**, as Android's passkey provider for browsers and apps. Android 14+, and
  **Google Play Services is not required** (only for using a passkey on another computer).
- **StrongBox protection**: every use, export, import and deletion asks for a Class 3 biometric or
  the device PIN, bound to the key operation. The app locks whenever it leaves the screen.
- **Secure-element passkeys** (optional): a passkey's private key can be created inside StrongBox
  itself, where neither the app nor Android can read it. P-256 only, and such a passkey is in no
  backup. Choose it for all new passkeys, or be asked each time.
- **Post-quantum and modern algorithms**: ML-DSA first, then ECDSA P-384 and
  RSA-3072 for sites not yet on post-quantum, then ECDSA P-256 and Ed25519, kept for
  broad compatibility though the NSA flagged them for replacement in December 2026 (see
  [SECURITY.md](docs/SECURITY.md)), in an order you can change. Supports the **PRF** extension
  for apps that encrypt with passkeys.
- **Phishing-resistant**: only privileged browsers may vouch for a website, the site must match the
  passkey (or list the website as a related origin), and apps must be listed in the site's
  Digital Asset Links file. The app repeats these checks on top of the browser's.
- **Encrypted backups** with a generated 10-word passphrase. Import only ever adds, and a new
  passkey for an account keeps the old one, marked "(old)".
- **Use on a computer**: a QR button scans the code a website shows on your computer.
- **Minimal network use**: only the checks above and, if you turn it on, site icons. No accounts,
  analytics or sync.
- Wooden chest look, or Material colours from your wallpaper.
- In English and Italian, following the phone's language or the app's own language setting.

More detail: [architecture](docs/ARCHITECTURE.md), [security model](docs/SECURITY.md),
[backups](docs/BACKUPS.md), [dependencies](docs/DEPENDENCIES.md), [building and releasing](docs/BUILDING.md).

## Using it

Needs a phone with **StrongBox** and a **secure lock screen**; the app refuses to run without
them. For a phone without StrongBox, and only for such a phone, there is a separate TEE edition
(`PasskeyChest-TEE-<version>.apk`), which keeps its keys in the phone's TEE instead. That is weaker
protection against an attacker who holds the phone: see [SECURITY.md](docs/SECURITY.md#editions).

1. Install the app, open it, tap **Open settings**, and enable PasskeyChest as a passkey provider
   (Settings → Passwords, passkeys & accounts).
2. **Chromium-based browsers** (Chrome, Vanadium, Brave, …) send passkeys to Google Play
   Services by default. In the browser, go to **Settings → Autofill services**, select **Autofill
   using another service**, then fully restart the browser.
3. Go to <https://webauthn.io>, register, then authenticate. Use the advanced settings there to
   test PRF and user verification.
4. To use a passkey on a computer, tap the QR button on the passkey list and scan the code the
   website shows (needs Google Play Services).
5. Export a backup from **Settings → Export backup**, and keep the 10-word passphrase safe.

> [!WARNING]
> **Post-quantum passkeys need Chrome on the computer when you use the QR code.** Safari and
> Firefox on a Mac, and Safari on an iPhone, remove ML-DSA from the website's request before it
> reaches your phone and ask for P-256 instead, so the passkey is created with P-256. If the
> website accepts only ML-DSA, it then rejects that passkey: delete it from PasskeyChest, since it
> can never be used. Creating passkeys in a browser on the phone itself is not affected.

## License

[MIT](LICENSE). Bundled third-party data (the English and Italian word lists and Google's privileged-browsers list)
and the libraries the app depends on stay under their own licenses, listed in
[LICENSE](LICENSE) and in the app under **Settings → Credits**.
