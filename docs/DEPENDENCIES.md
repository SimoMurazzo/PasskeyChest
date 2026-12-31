# Dependencies

All from Google Maven or Maven Central; versions are pinned in
[`gradle/libs.versions.toml`](../gradle/libs.versions.toml).
The app credits them, with their full license texts, under **Settings → Credits**
([`CreditsScreen.kt`](../app/src/main/java/app/passkeychest/ui/CreditsScreen.kt)); add an entry there
when a new runtime dependency arrives.

To list everything that ships in the APK, including indirect dependencies:

```sh
./gradlew :app:dependencies --configuration releaseRuntimeClasspath
```

**Runtime (shipped in the APK)**

| Library | Version | Used for |
|---|---|---|
| `androidx.credentials:credentials` | 1.6.0 | Credential provider API, request/response types, privileged-browser origin check (`CallingAppInfo.getOrigin`) |
| `org.bouncycastle:bcprov-jdk18on` | 1.87 | ML-DSA (FIPS 204), Ed25519 (RFC 8032), Argon2id; lightweight API only, no JCA provider registered |
| `com.google.zxing:core` | 3.6.0 | Reading the passkey QR code from camera frames |
| `com.google.guava:guava` | 33.8.0-android | Public suffix list for the RP ID and related-origins checks (also pulled in by CameraX) |
| `androidx.camera:camera-camera2`, `camera-lifecycle`, `camera-view` | 1.7.0 | Camera preview and frames for the QR scanner; pulls in Guava, Dagger and annotation libraries |
| `com.upokecenter:cbor` | 4.5.6 | CBOR in CTAP2 canonical form (COSE keys, attestation objects); pulls in `com.github.peteroupc:numbers` 1.8.2 and `datautilities` 1.1.0 |
| `androidx.compose:compose-bom` | 2026.12.00 | Pins Compose: `ui` 1.13.1, `material3` 1.5.0 |
| `androidx.activity:activity-compose` | 1.13.0 | Compose host activity, activity-result launchers (file picker) |
| `androidx.lifecycle:lifecycle-runtime-compose` | 2.11.1 | Lifecycle-aware refresh when the app resumes |
| `androidx.core:core-ktx` | 1.20.0 | Kotlin extensions for Android APIs |
| `org.jetbrains.kotlin:kotlin-stdlib` | 2.5.0 | Kotlin standard library |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | 1.9.0 (transitive) | Background work and awaiting the biometric prompt |

**Not used:** Google's `androidx.credentials.providerevents` libraries, the usual way to receive
[signals from sites](ARCHITECTURE.md#signals-from-sites). They need Play Services libraries that are closed source;
`provider/SignalService.kt` does it without them. No microG or Google code is included: only the
data format is the same.

Platform APIs (no extra dependency): Android Keystore/StrongBox, `BiometricPrompt`, JCA/Conscrypt
(AES-GCM, ECDSA P-256 and P-384, RSA-3072, SHA-256, SHA-384, HMAC), `org.json`.

**Bundled data**

| File | Source | Used for |
|---|---|---|
| `res/raw/diceware_wordlist.txt` | [EFF large Diceware wordlist](https://www.eff.org/dice) (7776 words) | Backup passphrases |
| `res/raw-it/diceware_wordlist.txt` | 7776 words sampled from [paroleitaliane](https://github.com/napolux/paroleitaliane) `60000_parole_italiane.txt` (MIT) | Backup passphrases in Italian |
| `res/raw/privileged_browsers.json` | [Google's privileged-apps list](https://www.gstatic.com/gpm-passkeys-privileged-apps/apps.json) | Which browsers may vouch for a web origin |

The Italian list was made once: from `60000_parole_italiane.txt` (SHA-256 `2d8d2ea8…762e803e`),
keep the words of 3 to 10 letters a–z only (no accents or apostrophes, which can be typed in more
than one way) that aren't in the repo's `lista_badwords.txt`, which leaves 55,277, then draw 7776
uniformly without replacement with a cryptographic random generator (Python
`random.SystemRandom().sample`) and sort them. It is fixed in the repo; it isn't regenerated.

The browser list is a snapshot. Refresh it now and then by downloading
`https://www.gstatic.com/gpm-passkeys-privileged-apps/apps.json` over
`app/src/main/res/raw/privileged_browsers.json`; until then, a browser added to Google's list
later is refused (see [SECURITY.md](SECURITY.md#browsers-phishing-resistant)).

**Test only:** `junit:junit` 4.13.2, `org.json:json` 20261213 (JVM stand-in for Android's `org.json`).

**Build:** Android Gradle Plugin 9.5.3, Kotlin Compose compiler plugin 2.5.0, Gradle 9.9.4
(wrapper verified by SHA-256).
