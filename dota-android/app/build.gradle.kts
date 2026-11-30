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
        versionCode = 7
        versionName = "0.4"

        //GitHub Actions подставляет owner/repo при сборке; в приложении адрес можно изменить.
        val repo = System.getenv("GITHUB_REPOSITORY") ?: "OWNER/REPO"
        val branch = System.getenv("DOTA_BRANCH") ?: "main"
        buildConfigField(
            "String",
            "EVENTS_URL",
            "\"https://raw.githubusercontent.com/$repo/$branch/dota-events.json\"",
        )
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
