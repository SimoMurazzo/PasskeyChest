# <img src="docs/icon.png" width="64" align="absmiddle" alt="">&nbsp; PasskeyChest

A minimal, skeuomorphic Android passkey provider. It stores only passkeys, protects them with
the phone's StrongBox secure element, and asks for your fingerprint or PIN every time one is
used. Requires **Android 14** or later, the first version that lets an app other than Google
Play Services provide passkeys.

## Screenshots

<table>
  <tr>
    <td><img src="docs/screenshots/home.png" width="200" alt="Passkey list"></td>
    <td><img src="docs/screenshots/details.png" width="200" alt="Passkey details"></td>
    <td><img src="docs/screenshots/settings.png" width="200" alt="Settings"></td>
    <td><img src="docs/screenshots/storage.png" width="200" alt="Choosing where new passkeys are kept"></td>
  </tr>
  <tr>
    <td align="center">Passkeys</td>
    <td align="center">Passkey details</td>
    <td align="center">Settings</td>
    <td align="center">Passkey storage</td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/qr.png" width="200" alt="Scanning a QR code to use a passkey on a computer"></td>
    <td><img src="docs/screenshots/sheet.png" width="200" alt="System sheet when creating a passkey, in dark mode"></td>
    <td><img src="docs/screenshots/storage-choice.png" width="200" alt="Asked where to keep a new passkey, over the website, in dark mode"></td>
    <td><img src="docs/screenshots/signal.png" width="200" alt="Notification that a website no longer accepts a passkey, after it was removed there, in dark mode"></td>
  </tr>
  <tr>
    <td align="center">Use on a computer</td>
    <td align="center">Creating a passkey</td>
    <td align="center">Where to keep it</td>
    <td align="center">Update from a site</td>
  </tr>
</table>

Screenshots use made-up accounts on `example.com` sites. The atom marks a post-quantum passkey;
a chip marks one kept in the secure element.

## Features

- **Passkeys only**, as Android's passkey provider for browsers and apps. Google Play Services is
  not required for daily use, only for using a passkey on another computer, for updates from
  sites, and for moving passkeys to or from another app.
- **StrongBox protection**: every use, export, import and deletion asks for biometric or the device
  PIN, bound to the key operation. The app locks whenever it leaves the screen.
- **Secure-element passkeys** (optional): a passkey's private key can be created inside StrongBox
  itself, where neither the app nor Android can read it. P-256 only, and such a passkey is in no
  backup. Choose it for all new passkeys, or be asked each time.
- **Post-quantum and modern algorithms**: ML-DSA first, then ECDSA P-384 and RSA-3072 for sites not
  yet on post-quantum, then ECDSA P-256 and Ed25519, kept for broad compatibility though the NSA
  flagged them for replacement in December 2026. Supports the PRF extension for apps that encrypt
  data with passkeys.
- **Phishing-resistant**: only privileged browsers may vouch for a website, the site must match the
  passkey (or list the website as a related origin), and apps must be listed in the site's Digital
  Asset Links file.
- **Encrypted backups** with a generated 10-word passphrase. Import only ever adds, and a new
  passkey for an account keeps the old one, marked "(old)".
- **Import from and export to other password managers** on the same phone, without a file. Only
  passkeys are kept of what the other app sends, and an export shows who is asking and lets you
  choose. Tried with Bitwarden; needs Google Play Services.
- **Use on a computer**: a QR button scans the code a website shows on your computer. The passkey
  itself is never sent to the computer.
- **In step with your accounts**: when a site says it no longer accepts a passkey, PasskeyChest
  stops offering it at sign-in and lists it under "No longer accepted". A renamed account is renamed
  too, and a notification tells you about each change. This works where the site and the browser
  support it.
- **Minimal network use**: only the checks above and, if you turn it on, site icons. No accounts,
  analytics or sync.

More detail: [architecture](docs/ARCHITECTURE.md), [security model](docs/SECURITY.md),
[backups](docs/BACKUPS.md), [dependencies](docs/DEPENDENCIES.md), [building and releasing](docs/BUILDING.md).

## Installation

<table>
  <tr>
    <th align="center">StrongBox edition (recommended)</th>
    <th align="center">TEE edition (phones without StrongBox)</th>
    <th align="center">APK downloads</th>
  </tr>
  <tr>
    <td align="center"><a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22app.passkeychest%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FSimoMurazzo%2FPasskeyChest%22%2C%22author%22%3A%22SimoMurazzo%22%2C%22name%22%3A%22PasskeyChest%22%2C%22additionalSettings%22%3A%22%7B%5C%22about%5C%22%3A%5C%22Passkey%20manager%20with%20post-quantum%20authentication%5C%22%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22%5EPasskeyChest-%5B0-9%5D%5C%22%7D%22%7D"><img src="docs/badges/obtainium.png" height="60" alt="Get it on Obtainium"></a></td>
    <td align="center"><a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22app.passkeychest.tee%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FSimoMurazzo%2FPasskeyChest%22%2C%22author%22%3A%22SimoMurazzo%22%2C%22name%22%3A%22PasskeyChest%20TEE%22%2C%22additionalSettings%22%3A%22%7B%5C%22about%5C%22%3A%5C%22Passkey%20manager%20with%20post-quantum%20authentication%5C%22%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22%5EPasskeyChest-TEE-%5B0-9%5D%5C%22%7D%22%7D"><img src="docs/badges/obtainium.png" height="60" alt="Get the TEE edition on Obtainium"></a></td>
    <td align="center"><a href="https://github.com/SimoMurazzo/PasskeyChest/releases/latest"><img src="docs/badges/github.png" height="60" alt="Get it on GitHub"></a></td>
  </tr>
</table>

To check an APK before or after installing it, for example with
[AppVerifier](https://github.com/soupslurpr/AppVerifier), compare its package name and signing
certificate with these. The package name is `app.passkeychest` for the StrongBox edition and
`app.passkeychest.tee` for the TEE edition; both are signed with the same certificate, whose
SHA-256 fingerprint is:

```
0A:B7:50:75:B2:6F:7B:A8:64:43:45:84:F1:63:91:61:83:E5:CD:19:7B:AA:46:BB:24:FE:50:5B:FA:EF:E9:63
```

On a computer, the `certificate SHA-256 digest` line of
`apksigner verify --print-certs PasskeyChest-<version>.apk` shows the same fingerprint, in
lowercase without colons.

## Using it

Needs a phone with **StrongBox** and a **secure lock screen**; the app refuses to run without
them. For a phone without StrongBox, and only for such a phone, there is a separate TEE edition,
which keeps its keys in the phone's TEE instead. That is weaker protection against an attacker
who holds the phone: see [SECURITY.md](docs/SECURITY.md#editions).

1. Install the app, open it, tap **Open settings**, and enable PasskeyChest as a passkey provider
   (Settings → Passwords, passkeys & accounts).
2. **Chromium-based browsers** (Chrome, Vanadium, Brave, …) send passkeys to Google Play
   Services by default. In the browser, go to **Settings → Autofill services**, select **Autofill
   using another service**, then restart the browser.
3. Go to <https://webauthn.io>, register, then authenticate. Use the advanced settings there to
   test PRF and user verification.
4. To use a passkey on a computer, tap the QR button on the passkey list and scan the code the
   website shows (needs Google Play Services).
5. Export a backup from **Settings → Export backup**, and keep the 10-word passphrase safe.
6. To bring passkeys over from another password manager, use **Settings → Import from another app**.
   To send some to one, turn on **Settings → Allow export to other apps**, then start the import in
   the other app and choose PasskeyChest.

> [!CAUTION]
> **Don't remove your phone's screen lock.** Removing the PIN, pattern or password permanently
> destroys PasskeyChest's keys, and with them every passkey on the phone. Passkeys in a backup can
> be restored; those kept in the secure element can't.

## License

[MIT](LICENSE). Bundled third-party data (the English and Italian word lists and Google's privileged-browsers list)
and the libraries the app depends on stay under their own licenses, listed in
[LICENSE](LICENSE) and in the app under **Settings → Credits**. The download badges in this
README are under their own licenses too, listed in [LICENSE](LICENSE).
