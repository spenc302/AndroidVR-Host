plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.androidvrhost"
    buildFeatures { aidl = true }
    compileSdk = 36
    defaultConfig {
        applicationId = "com.androidvrhost"
        minSdk = 29
        targetSdk = 35
        versionCode = 7
        versionName = "0.7.0"
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("com.flyfishxu:kadb-android:2.1.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
}
