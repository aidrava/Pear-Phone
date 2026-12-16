plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "xyz.pearos.camera"
    compileSdk = 35
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    defaultConfig { applicationId = "xyz.pearos.camera"; minSdk = 29; targetSdk = 35; versionCode = 1; versionName = "1.0" }
}
dependencies {
    val c = "1.4.1"
    implementation("androidx.camera:camera-core:$c")
    implementation("androidx.camera:camera-camera2:$c")
    implementation("androidx.camera:camera-lifecycle:$c")
    implementation("androidx.camera:camera-view:$c")
    implementation("androidx.camera:camera-video:$c")
    implementation("androidx.camera:camera-extensions:$c")
    implementation("androidx.appcompat:appcompat:1.7.0")
}
