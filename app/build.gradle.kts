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
        // GitHub gives every build a higher number, so that each one installs over the last.
        val build = System.getenv("QUOIN_BUILD")?.toInt()
        versionCode = if (build != null) 1000 + build else 2
        versionName = System.getenv("QUOIN_VERSION") ?: "0.2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    // Tests that run both on the computer and on a device.
    for (set in listOf("test", "androidTest")) sourceSets.getByName(set).java.srcDir("src/sharedTest/kotlin")
    // A key of your own, given through the environment, lets each build install over the last one.
    val keystore = System.getenv("QUOIN_KEYSTORE")
    if (keystore != null) signingConfigs.getByName("debug") {
        storeFile = file(keystore)
        storePassword = System.getenv("QUOIN_KEYSTORE_PASSWORD")
        keyPassword = System.getenv("QUOIN_KEYSTORE_PASSWORD")
        keyAlias = System.getenv("QUOIN_KEY_ALIAS")
    }
    buildFeatures { aidl = true }
    // Lists the translated languages for Android's own per-app language setting.
    androidResources { generateLocaleConfig = true }
    buildTypes {
        // Adds two made-up test languages, English (XA) and Arabic (XB); see docs/TRANSLATING.md.
        debug { isPseudoLocalesEnabled = true }
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all {
            it.maxHeapSize = "4g" // every Android version is loaded into the same process
            it.testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            // Only some versions: ./gradlew testDebugUnitTest -Pandroid=26,30
            providers.gradleProperty("android").orNull?.let { v -> it.systemProperty("robolectric.enabledSdks", v) }
        }
    }
    lint {
        abortOnError = true
        // Translations arrive bit by bit, so gaps and leftovers are normal. A wrong placeholder would crash, so that still fails.
        disable += listOf("MissingTranslation", "MissingQuantity", "ImpliedQuantity", "ExtraTranslation", "UnusedQuantity")
        error += listOf("StringFormatInvalid", "StringFormatMatches", "StringFormatCount", "HardcodedText")
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.preference:preference-ktx:1.2.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
