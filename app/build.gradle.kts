plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "xyz.pearos.journal"
    compileSdk = 35
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    defaultConfig { applicationId = "xyz.pearos.journal"; minSdk = 29; targetSdk = 35; versionCode = 1; versionName = "1.0" }
}
dependencies { implementation("androidx.core:core:1.13.1") }
