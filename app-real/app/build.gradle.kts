plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.umbra.xmr.real"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.umbra.xmr.real"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.0.1-real"

        // Molly Monero Wallet SDK ships arm64-v8a / armeabi-v7a / x86_64 native libs.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    signingConfigs {
        create("debugLocal") {
            // Same debug key as the prototype. This is a TEST key:
            // production distribution needs a private release key.
            storeFile = file("../../app/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debugLocal")
        }
        release {
            signingConfig = signingConfigs.getByName("debugLocal")
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    // Carteira Monero real: wallet2 oficial embutido (equipe Molly), GPL-3.0.
    implementation("im.molly:monero-wallet-sdk:1.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("com.google.zxing:core:3.5.3")
}
