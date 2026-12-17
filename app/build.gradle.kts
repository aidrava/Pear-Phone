plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "xyz.pearos.browser"
    compileSdk = 35
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    defaultConfig {
        applicationId = "xyz.pearos.browser"
        minSdk = 29
        targetSdk = 29
        versionCode = 1
        versionName = "1.0"
    }
    lint { abortOnError = false; checkReleaseBuilds = false }
}
dependencies {
    val m3 = "1.5.1"
    for (x in listOf("exoplayer", "exoplayer-hls", "exoplayer-dash", "ui", "transformer")) implementation("androidx.media3:media3-$x:$m3")
    testImplementation("junit:junit:4.13.2")
}
