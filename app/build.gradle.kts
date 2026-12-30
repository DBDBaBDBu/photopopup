plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.clover.photopopup"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.clover.photopopup"
        minSdk = 26
        targetSdk = 34
        versionCode = 13
        versionName = "ver.13"
    }

    signingConfigs {
        create("fixed") {
            storeFile = file("photopopup.keystore")
            storePassword = "android"
            keyAlias = "photopopup"
            keyPassword = "android"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("fixed")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }
}
