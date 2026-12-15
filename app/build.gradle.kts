plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Release builds on GitHub get their version from the tag (v1.2.3) and their key from
// repository secrets; see .github/workflows/release.yml. Local builds use the defaults.
val appVersion = providers.environmentVariable("OYSTER_VERSION").orNull ?: "0.1.0"
val releaseKeystore = providers.environmentVariable("OYSTER_KEYSTORE").orNull

/** 1.2.3 -> 10203, so every newer version installs over the older one. */
fun versionCodeOf(version: String): Int {
    val (major, minor, patch) = version.substringBefore('-').split('.').map { it.toInt() } + listOf(0, 0)
    return major * 10_000 + minor * 100 + patch
}

android {
    namespace = "app.oyster.terminal"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "app.oyster.terminal"
        minSdk = 26
        targetSdk = 36
        versionCode = versionCodeOf(appVersion)
        versionName = appVersion
        // PRoot binaries are only bundled for arm64 for now (see tools/fetch-proot.sh).
        ndk { abiFilters += listOf("arm64-v8a") }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Native "libraries" include the PRoot executables; they must be extracted to disk to be run.
    packaging {
        jniLibs { useLegacyPackaging = true }
        // Licence texts and build metadata from dependencies; THIRD_PARTY_NOTICES.md covers them.
        resources {
            excludes += listOf(
                "META-INF/**/LICENSE*", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/DEPENDENCIES",
                "META-INF/*.version", "META-INF/**/*.kotlin_module", "kotlin/**", "DebugProbesKt.bin",
                // Data for commons-codec features Oyster does not use (phonetic encoders).
                "org/apache/commons/codec/**",
            )
        }
    }

    // Only English text is shipped; drops translations of library strings.
    androidResources { localeFilters += listOf("en") }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = providers.environmentVariable("OYSTER_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("OYSTER_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("OYSTER_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        release {
            // R8 removes unused code from Compose and the other libraries: most of the APK.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // The release key on GitHub; the debug key for local builds.
            signingConfig = signingConfigs.getByName(if (releaseKeystore != null) "release" else "debug")
        }
    }
}

dependencies {
    implementation(project(":terminal-view"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.biometric)
    // biometric pulls an old fragment whose FragmentActivity rejects the
    // request codes the Activity Result API uses: pin a current one.
    implementation(libs.androidx.fragment)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.commons.compress)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
