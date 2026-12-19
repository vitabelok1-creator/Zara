plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.zara.assistant"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.zara.assistant"
        minSdk = 26
        targetSdk = 35
        versionCode = 19
        versionName = "1.3.3-DIAG"
        // Target the arm64 Android phone and avoid packaging unused ABIs.
        ndk { abiFilters += listOf("arm64-v8a") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("com.alphacephei:vosk-android:0.3.47")
    implementation(project(":llama-lib"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
