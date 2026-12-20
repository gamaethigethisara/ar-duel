plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val build = (System.getenv("BUILD_NUMBER") ?: "1").toInt()
android {
    namespace = "com.thisara.arduel"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.thisara.arduel"
        minSdk = 26
        targetSdk = 35
        versionCode = build
        versionName = "1.0.$build"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    // A public key for installing outside Play, like a debug key: it lets new builds update old ones, nothing more.
    // Use a private key before publishing to a store.
    signingConfigs {
        create("sideload") { storeFile = file("sideload.jks"); storePassword = "arduel-sideload"; keyAlias = "arduel"; keyPassword = "arduel-sideload" }
    }
    buildTypes {
        debug { ndk { abiFilters += listOf("x86_64", "arm64-v8a") } }
        release {
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            signingConfig = signingConfigs["sideload"]
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    androidResources { noCompress += listOf("wav") }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    val camerax = "1.4.2"
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    implementation("com.google.mlkit:pose-detection:18.0.0-beta5")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
