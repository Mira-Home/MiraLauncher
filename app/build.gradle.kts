plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "org.quoinlauncher"
    compileSdk = 35
    defaultConfig {
        applicationId = "org.quoinlauncher"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }
    // A key of your own, given through the environment, lets each build install over the last one.
    val keystore = System.getenv("QUOIN_KEYSTORE")
    if (keystore != null) signingConfigs.getByName("debug") {
        storeFile = file(keystore)
        storePassword = System.getenv("QUOIN_KEYSTORE_PASSWORD")
        keyPassword = System.getenv("QUOIN_KEYSTORE_PASSWORD")
        keyAlias = System.getenv("QUOIN_KEY_ALIAS")
    }
    buildFeatures { aidl = true }
    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isIncludeAndroidResources = true }
    lint { abortOnError = true }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.preference:preference-ktx:1.2.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
}
