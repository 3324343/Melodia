plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Tag editor backend: TagLib for Android. Set melodia.taglib=false in gradle.properties to build without it.
val taglibEnabled = project.findProperty("melodia.taglib") != "false"

android {
    namespace = "com.melodia.player"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.melodia.player"
        minSdk = 29
        targetSdk = 36
        // CI passes these (-Pmelodia.versionName / -Pmelodia.versionCode); local builds use the defaults.
        versionCode = (project.findProperty("melodia.versionCode") as String?)?.toIntOrNull() ?: 1
        versionName = (project.findProperty("melodia.versionName") as String?) ?: "1.0"
    }
    // Release signing comes from the environment (GitHub Actions) or gradle properties. Without a keystore the
    // release build falls back to the debug key, so it still installs.
    val releaseKeystore = System.getenv("MELODIA_KEYSTORE") ?: project.findProperty("melodia.keystore") as String?
    signingConfigs {
        if (releaseKeystore != null && file(releaseKeystore).exists()) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("MELODIA_KEYSTORE_PASSWORD")
                    ?: project.findProperty("melodia.keystorePassword") as String?
                keyAlias = System.getenv("MELODIA_KEY_ALIAS") ?: project.findProperty("melodia.keyAlias") as String?
                keyPassword = System.getenv("MELODIA_KEY_PASSWORD")
                    ?: project.findProperty("melodia.keyPassword") as String?
            }
        }
    }
    buildTypes {
        release {
            // Release builds are far faster than debug (no debuggable overhead, R8-optimised Compose).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Your own key when configured, otherwise the debug key so it installs without a keystore.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    sourceSets {
        // The real TagLib backend, or a stub with the same API when TagLib is switched off.
        getByName("main").java.srcDir(if (taglibEnabled) "src/taglib/kotlin" else "src/notaglib/kotlin")
    }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

dependencies {
    // Compose + Material 3 (Expressive APIs live in 1.4.0+)
    implementation(platform("androidx.compose:compose-bom:2025.09.00"))
    implementation("androidx.compose.material3:material3:1.4.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.documentfile:documentfile:1.1.0")

    // Playback + media session + Cast
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-session:1.8.0")
    implementation("androidx.media3:media3-cast:1.8.0")
    implementation("androidx.mediarouter:mediarouter:1.8.1")
    implementation("com.google.android.gms:play-services-cast-framework:22.1.0")

    // Album art + tiny LAN HTTP server (lets a Cast device pull local files)
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.nanohttpd:nanohttpd:2.3.1")

    // Dominant-colour extraction from album art
    implementation("androidx.palette:palette:1.0.0")

    // TagLib (C++) for Android: reads/writes MP3, FLAC, M4A, Ogg, Opus and WAV tags.
    if (taglibEnabled) {
        implementation("io.github.kyant0:taglib:" + (project.findProperty("melodia.taglibVersion") ?: "1.0.+"))
    }

    // Optional FFmpeg audio decoders (Media3 publishes no official prebuilt artifact, so this uses the
    // Jellyfin build). Opt in with melodia.ffmpeg=true in gradle.properties. Its version must match
    // your Media3 version: set melodia.ffmpegVersion accordingly.
    if (project.findProperty("melodia.ffmpeg") == "true") {
        implementation(
            "org.jellyfin.media3:media3-ffmpeg-decoder:" + (project.findProperty("melodia.ffmpegVersion") ?: "1.8.0+1")
        )
    }
}
