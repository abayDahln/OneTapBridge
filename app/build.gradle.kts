plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.example.onetapbridge"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.onetapbridge"
        minSdk = 26
        targetSdk = 37
        versionCode = 4
        versionName = "1.0.3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        aidl = true
    }

    buildTypes {
        release {
            // Distribution uses the debug variant (see .github/workflows/release.yml).
            // The release variant still exists for local use and falls back to debug signing.
            signingConfig = signingConfigs.getByName("debug")
            // NOTE: AGP's aggressive cross-package `optimization { packageScope = ... }`
            // was removed: it caused a runtime IllegalAccessError in the release build
            // (R8 rewrote kotlin.collections internals used by androidx.fragment).
            // The default R8 configuration is used instead.
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}