plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.pocketdev.sonance2"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.pocketdev.sonance2"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        val configuredBackendUrl = (project.findProperty("SONANCE_BACKEND_URL") as? String)
            ?.trim()
            ?.replace("\"", "\\\"")
            ?: ""
        buildConfigField("String", "DEFAULT_BACKEND_URL", "\"$configuredBackendUrl\"")
    }

    // Release APK signing (credentials supplied by GitHub Actions)
    val releaseStoreFile = System.getenv("SONANCE_KEYSTORE_PATH")
    val releaseStorePassword = System.getenv("SONANCE_KEYSTORE_PASSWORD")
    val releaseKeyAlias = System.getenv("SONANCE_KEY_ALIAS")
    val releaseKeyPassword = System.getenv("SONANCE_KEY_PASSWORD")

    signingConfigs {
        create("release") {
            if (!releaseStoreFile.isNullOrBlank()) {
                storeFile = file(releaseStoreFile)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            if (
                !releaseStoreFile.isNullOrBlank() &&
                !releaseStorePassword.isNullOrBlank() &&
                !releaseKeyAlias.isNullOrBlank() &&
                !releaseKeyPassword.isNullOrBlank()
            ) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.10" }
    packaging {
        resources {
            excludes += setOf(
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/DEPENDENCIES",
                "META-INF/AL2.0",
                "META-INF/LGPL2.1"
            )
        }
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.0.4")

    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.activity:activity-compose:1.8.2")

    // Compose
    implementation("androidx.compose.ui:ui:1.6.1")
    implementation("androidx.compose.foundation:foundation:1.6.1")
    implementation("androidx.compose.material3:material3:1.2.0")
    implementation("androidx.compose.material:material-icons-extended:1.6.1")
    implementation("androidx.compose.animation:animation:1.6.1")
    implementation("androidx.compose.ui:ui-tooling-preview:1.6.1")

    // Navigation
    implementation("androidx.navigation:navigation-compose:2.7.6")

    // Lifecycle
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.7.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.7.0")

    // Media3 ExoPlayer for audio & video (progressive + HLS)
    implementation("androidx.media3:media3-exoplayer:1.2.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.2.1")
    implementation("androidx.media3:media3-session:1.2.1")
    implementation("androidx.media3:media3-ui:1.2.1")

    // Coil for image loading
    implementation("io.coil-kt:coil-compose:2.5.0")

    // NewPipeExtractor + OkHttp + JSON
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.json:json:20231013")

    // Prebuilt llama.cpp Android AAR (arm64-v8a + x86_64, Qwen3-compatible GGUF runtime)
    implementation("net.ladenthin:llama-android:6.0.0")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

    // Unit tests
    testImplementation("junit:junit:4.13.2")
}
