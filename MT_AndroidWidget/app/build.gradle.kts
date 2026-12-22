plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.murajaah.sabaqwidget"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.murajaah.sabaqwidget"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.3"
    }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.compose.runtime:runtime:1.6.8")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
}
