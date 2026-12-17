plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "xyz.pearos.phone"
    compileSdk = 35
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    defaultConfig {
        applicationId = "xyz.pearos.phone"
        minSdk = 29
        targetSdk = 34
        versionCode = 1
        versionName = "0.1"
    }
}
dependencies {
    implementation("com.googlecode.libphonenumber:geocoder:3.45")
}
