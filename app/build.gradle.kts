plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jsoup:jsoup:1.18.3")
}

android {
    namespace = "com.alward.advanced"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.alward.advanced"
        minSdk = 23
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
