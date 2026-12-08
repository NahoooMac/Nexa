plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.kapt")
}
android {
    namespace = "com.nexa.finance"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.nexa.finance"
        minSdk = 26
        targetSdk = 35
        versionCode = 16
        versionName = "1.4.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Nexa web's Firebase project (shebacine). These values are public web-client configuration.
        buildConfigField("String", "FIREBASE_API_KEY", "\"AIzaSyBgkLFXc2oWppSauu-4nAYsyZHhxZctiGk\"")
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"shebacine\"")
        buildConfigField("String", "FIREBASE_APP_ID", "\"1:255641134678:web:836ea32220e0f678537df7\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"255641134678-i92koj2o13gkp0e80jq0f2akaqsd01kd.apps.googleusercontent.com\"")
    }
    // One fixed signing key for local and CI builds, so the SHA-1 registered in Firebase for
    // Google sign-in never changes and new builds install over old ones.
    signingConfigs {
        create("nexa") {
            storeFile = rootProject.file("signing/nexa.keystore")
            storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android"
        }
    }
    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("nexa") }
        // Release = not debuggable + baseline profiles: much smoother scrolling than the debug build. Same key, so it updates in place.
        getByName("release") { signingConfig = signingConfigs.getByName("nexa"); isMinifyEnabled = false }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.room:room-runtime:2.7.0")
    implementation("androidx.room:room-ktx:2.7.0")
    kapt("androidx.room:room-compiler:2.7.0")
    // Sync with Nexa web (Firebase Auth + Firestore, offline cache included)
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    // Google sign-in with Android's account picker
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    testImplementation("junit:junit:4.13.2")
}
