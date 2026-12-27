# Building and releasing

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

The **Build APK** GitHub workflow (`workflow_dispatch`) has three jobs:

1. **build** runs the tests and uploads the debug and unsigned release APKs as an artifact. It
   has no secrets and can't write to the repository: the third-party code a build runs (Gradle
   plugins, libraries, tests) never sees the signing key or a write token.
2. **sign** signs that release APK with `apksigner` and uploads it as
   `PasskeyChest-<versionName>.apk`. It runs no project code. It signs only if these repository
   secrets exist: `SIGNING_KEYSTORE_BASE64`, `SIGNING_KEYSTORE_PASSWORD`, `SIGNING_KEY_ALIAS`,
   `SIGNING_KEY_PASSWORD`. It runs in the `release` environment: add required reviewers to it in
   the repository settings to approve each use of the key.
3. **publish**, when **Publish a GitHub release** is ticked, publishes the signed APK as a release
   tagged `v<versionName>`. It is the only job that can write to the repository. It fails if the
   APK wasn't signed or that release already exists, so bump `versionCode` and `versionName` in
   `app/build.gradle.kts` before each release.

The debug APK installs as `app.passkeychest.debug`.

The build setup (Gradle and Kotlin versions, stripped permissions, pinned CI actions) is described
in [ARCHITECTURE.md](ARCHITECTURE.md#build-and-ci).
