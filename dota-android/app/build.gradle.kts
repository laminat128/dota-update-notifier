plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.dotanotify"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.dotanotify"
        minSdk = 24
        targetSdk = 35
        versionCode = 21
        versionName = "1.3.0"

        //GitHub Actions подставляет owner/repo при сборке; в приложении адрес можно изменить.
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
            storeFile = file(System.getenv("KEYSTORE_FILE") ?: "dotachecker.jks")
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

dependencies {
    implementation("androidx.work:work-runtime-ktx:2.9.1")
}
