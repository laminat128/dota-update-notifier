plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Точная копия первой версии приложения (коммит d1fa06f), собранная под
// отдельным package name, чтобы её можно было установить рядом с текущей.
android {
    namespace = "com.example.dotanotify.legacy"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.dotanotify.legacy"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        val repo = System.getenv("GITHUB_REPOSITORY") ?: "OWNER/REPO"
        val branch = System.getenv("DOTA_BRANCH") ?: "main"
        buildConfigField(
            "String",
            "EVENTS_URL",
            "\"https://raw.githubusercontent.com/$repo/$branch/dota-events.json\"",
        )
    }

    signingConfigs {
        create("release") {
            storeFile = file(System.getenv("LEGACY_KEYSTORE_FILE") ?: "../app/dotachecker.jks")
            storePassword = System.getenv("KEYSTORE_PASSWORD") ?: ""
            keyAlias = System.getenv("KEY_ALIAS") ?: "dotachecker"
            keyPassword = System.getenv("KEY_PASSWORD") ?: ""
        }
    }

    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}
