# Building and releasing

```sh
./gradlew :app:testStrongboxDebugUnitTest :app:testTeeDebugUnitTest :app:assembleDebug :app:assembleRelease
```

The app is built in two editions, as product flavors of the same code:

| Edition | Flavor | Application ID | Debug application ID |
|---|---|---|---|
| StrongBox | `strongbox` | `app.passkeychest` | `app.passkeychest.debug` |
| TEE | `tee` | `app.passkeychest.tee` | `app.passkeychest.tee.debug` |

Both are named PasskeyChest on the phone. What each is for is in
[SECURITY.md](SECURITY.md#editions), and how they differ in the code in
[ARCHITECTURE.md](ARCHITECTURE.md#build-and-ci). The tests run once for each edition: they are
the same except for one that pins the edition's key hardware (`EditionTest`).

The **Build APK** GitHub workflow (`workflow_dispatch`) has three jobs:

1. **build** runs the tests and uploads the debug and unsigned release APKs of both editions as
   an artifact. It has no secrets and can't write to the repository: the third-party code a
   build runs (Gradle plugins, libraries, tests) never sees the signing key or a write token.
2. **sign** first checks each release APK: its application ID, its version, that the StrongBox
   edition's manifest requires StrongBox and the TEE edition's doesn't, and that it isn't
   debuggable. It then signs the two with `apksigner`, with the same key, and uploads them as
   `PasskeyChest-<versionName>.apk` and `PasskeyChest-TEE-<versionName>.apk`. It runs no project
   code. It signs only if these repository secrets exist: `SIGNING_KEYSTORE_BASE64`,
   `SIGNING_KEYSTORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`. It runs in the
   `release` environment: add required reviewers to it in the repository settings to approve
   each use of the key.
3. **publish**, when **Publish a GitHub release** is ticked, publishes the signed APKs as a release
   tagged `v<versionName>`. It is the only job that can write to the repository. It fails if the
   APKs weren't signed or that release already exists, so bump `versionCode` and `versionName` in
   `app/build.gradle.kts` before each release.

The build setup (Gradle and Kotlin versions, stripped permissions, pinned CI actions) is described
in [ARCHITECTURE.md](ARCHITECTURE.md#build-and-ci).
