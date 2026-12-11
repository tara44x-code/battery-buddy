plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.batterybuddy.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.batterybuddy.app"
        minSdk = 28
        targetSdk = 34
        // every GitHub build gets a higher number, so the app can tell when an update exists
        val build = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionCode = build
        versionName = "1.$build"
    }

    signingConfigs {
        create("buddy") {
            storeFile = file("buddy.keystore")
            storePassword = "buddy123"
            keyAlias = "buddy"
            keyPassword = "buddy123"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("buddy")
        }
        debug {
            signingConfig = signingConfigs.getByName("buddy")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
}
