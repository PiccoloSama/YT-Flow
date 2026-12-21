plugins {
    id("com.android.application")
    // AGP 9.4.1 provides Kotlin support; this plugin configures Compose compilation.
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "pl.ytflow.app"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "pl.ytflow.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 60
        versionName = "0.9.40"
    }

    // Run from Android Studio installs a separate test app, so no release signing
    // or uninstalling the user's normal YT Flow installation is needed for each test.
    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core:1.19.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    // NewPipe Extractor: YouTube search metadata and thumbnails.
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1")

    // HTTP client used by the NewPipe Extractor Downloader adapter.
    implementation("com.squareup.okhttp3:okhttp:5.5.1")

    // Image loading for thumbnails in search results.
    implementation("io.coil-kt.coil3:coil-compose:3.6.3")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")

    // Runs extraction away from the UI thread.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    // NewPipe Extractor needs NIO API desugaring when minSdk is below 33.
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")

    // Foreground playback engine plus DASH/HLS manifest support.
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.11.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.11.1")
    implementation("androidx.media3:media3-ui:1.11.1")
    implementation("androidx.media3:media3-session:1.11.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.11.1")

    testImplementation("junit:junit:4.13.2")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
