plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.androidvrhost.questclient"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.androidvrhost.questclient"
        minSdk = 29
        targetSdk = 32
        versionCode = 4
        versionName = "0.4.0"
        externalNativeBuild {
            cmake { cppFlags += listOf("-std=c++17", "-Wall", "-Wextra") }
        }
    }
    buildFeatures { prefab = true }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    // Meta Quest requires the Khronos Android loader 1.0.34 or newer.
    implementation("org.khronos.openxr:openxr_loader_for_android:1.1.65")
}
