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
        versionCode = 1
        versionName = "1.0"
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
