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
        versionCode = 1
        versionName = "1.0.0-real"

        // Molly Monero Wallet SDK ships arm64-v8a / armeabi-v7a / x86_64 native libs.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    signingConfigs {
        create("debugLocal") {
            // Same debug key as the prototype, kept in the project so the
            // SHA-1 is stable for Google OAuth configuration. This is a
            // TEST key: production distribution needs a private release key.
            // Keystore de teste LOCAL, fora do repositório público.
            // Quem clonar: gere a sua (keytool) neste caminho ou remova
            // este signingConfig para usar a debug padrão do Android.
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
    // Login Google (opcional, só backup). Requer credenciais OAuth do usuário;
    // ver GOOGLE-SETUP.md. Sem credenciais o app explica o que falta.
    implementation("com.google.android.gms:play-services-auth:21.3.0")
}
