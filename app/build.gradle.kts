plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "xyz.pearos.calendar"
    compileSdk = 35
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    defaultConfig {
        applicationId = "xyz.pearos.calendar"
        minSdk = 29
        targetSdk = 29
        versionCode = 1
        versionName = "1.0"
    }
    lint { abortOnError = false; checkReleaseBuilds = false }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
}
