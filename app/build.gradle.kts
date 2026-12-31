plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.passkeychest"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "app.passkeychest"
        // Android 14 is the first release with third-party credential providers in the
        // framework (no Google Play Services needed on the provider side).
        minSdk = 34
        targetSdk = 37
        versionCode = 17
        versionName = "1.7.0"
    }

    // Only the app's own languages: libraries otherwise bring strings in dozens more.
    androidResources {
        localeFilters += listOf("en", "it")
    }

    // Optional release signing, driven by environment variables (used by CI when secrets exist).
    val ksFile = System.getenv("SIGNING_KEYSTORE_FILE")
    signingConfigs {
        if (ksFile != null) {
            create("release") {
                storeFile = file(ksFile)
                storePassword = System.getenv("SIGNING_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // ARM phones only; the debug build keeps x86 for the emulator.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            if (ksFile != null) signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    // Two editions. "strongbox" is the app itself: StrongBox or nothing. "tee" is a separate app
    // for phones without StrongBox, which keeps its keys in the TEE there. The switch is the
    // constant in each edition's own Edition.kt (src/strongbox, src/tee).
    flavorDimensions += "edition"
    productFlavors {
        create("strongbox") {
            dimension = "edition"
            isDefault = true
        }
        create("tee") {
            dimension = "edition"
            applicationIdSuffix = ".tee"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The app's language can be chosen in Android's per-app language setting, so every language
    // must be installed: an app bundle split by language would only carry the phone's own.
    bundle {
        language {
            enableSplit = false
        }
    }

    buildFeatures {
        compose = true
    }

    packaging {
        // Library metadata the app never reads; the licences are shown on the Credits screen.
        resources.excludes += setOf(
            "META-INF/versions/**", "META-INF/*.kotlin_module", "META-INF/LICENSE*", "META-INF/NOTICE*",
            "META-INF/androidx/**", "META-INF/*.version", "kotlin/**", "DebugProbesKt.bin",
            "org/bouncycastle/**/*.properties",
        )
    }

    dependenciesInfo {
        // No Google-signed dependency metadata blob in the APK.
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.credentials)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.bouncycastle.prov)
    implementation(libs.cbor)
    implementation(libs.zxing.core)
    implementation(libs.guava)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}
