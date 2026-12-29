plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Versions are kept here so a failed dependency resolution is a one-line fix.
val composeVersion = "1.10.0"
val material3Version = "1.4.0"
val media3Version = "1.9.0"
val lifecycleVersion = "2.10.0"
val activityVersion = "1.12.0"
val coreKtxVersion = "1.17.0"

android {
    namespace = "com.ironlogic.veyra"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.ironlogic.veyra"
        minSdk = 26
        targetSdk = 36
        versionCode = 7
        versionName = "0.7.0"
    }

    // One fixed key, so that a new APK installs over the old one. The key file is never in the
    // repository: CI writes it from a secret and passes its path here.
    val keystore = System.getenv("VEYRA_KEYSTORE")?.let { file(it) }?.takeIf { it.isFile }
    if (keystore != null) {
        signingConfigs {
            create("veyra") {
                storeFile = keystore
                storePassword = "veyra-player"
                keyAlias = "veyra"
                keyPassword = "veyra-player"
            }
        }
    }

    buildTypes {
        if (keystore != null) {
            getByName("debug") { signingConfig = signingConfigs.getByName("veyra") }
        }
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:$coreKtxVersion")
    implementation("androidx.activity:activity-compose:$activityVersion")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:$lifecycleVersion")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:$lifecycleVersion")

    implementation("androidx.compose.ui:ui:$composeVersion")
    implementation("androidx.compose.foundation:foundation:$composeVersion")
    implementation("androidx.compose.animation:animation:$composeVersion")
    implementation("androidx.compose.material3:material3:$material3Version")

    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-ui:$media3Version")
    implementation("androidx.media3:media3-session:$media3Version")

    testImplementation("junit:junit:4.13.2")
}
