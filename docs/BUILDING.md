# Building and releasing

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

The build setup (Gradle and Kotlin versions, stripped permissions, pinned CI actions) is described
in [ARCHITECTURE.md](ARCHITECTURE.md#build-and-ci).
