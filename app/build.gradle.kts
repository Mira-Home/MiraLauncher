plugins {
    id("com.android.application")
}

// Wallpaper zoom needs a call that Android hides from apps, and a library to reach it. -Pzoom=false builds Mira without all of that.
val zoom = providers.gradleProperty("zoom").orNull != "false"

// GitHub names every build it publishes, such as 0.4.0-dev.152. This is the version that is being worked on.
val named = System.getenv("MIRA_VERSION") ?: "0.6.0"

/** Any other build says which one it follows and how many changes later it was made, such as 0.4.0-dev.152+13. It is not the release yet. */
fun unnamed(next: String): String {
    fun git(vararg a: String) = try { providers.exec { commandLine("git", *a); isIgnoreExitValue = true }.standardOutput.asText.get().trim() } catch (_: Exception) { "" }
    if ("v$next" in git("tag", "--points-at", "HEAD").lines()) return next
    val (last, later) = Regex("v(.+)-(\\d+)-g\\w+").matchEntire(git("describe", "--tags", "--long", "--match", "v$next", "--match", "v$next-*"))?.destructured
        ?: return git("rev-parse", "--short", "HEAD").let { if (it.isEmpty()) next else "$next-dev+$it" }
    return if (later == "0") last else "$last+$later"
}

android {
    namespace = "app.miralauncher"
    compileSdk = 37
    defaultConfig {
        applicationId = "app.miralauncher"
        minSdk = 26
        targetSdk = 36
        // GitHub gives every build a higher number, so that each one installs over the last.
        val build = System.getenv("MIRA_BUILD")?.toInt()
        versionCode = if (build != null) 1000 + build else 3
        versionName = if (System.getenv("MIRA_VERSION") != null) named else unnamed(named)
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    // Tests that run both on the computer and on a device.
    for (set in listOf("test", "androidTest")) sourceSets.getByName(set).kotlin.directories += "src/sharedTest/kotlin"
    sourceSets.getByName("main").kotlin.directories += if (zoom) "src/zoom/kotlin" else "src/nozoom/kotlin"
    // A key of your own, given through the environment, lets each build install over the last one.
    val keystore = System.getenv("MIRA_KEYSTORE")
    if (keystore != null) signingConfigs.getByName("debug") {
        storeFile = file(keystore)
        storePassword = System.getenv("MIRA_KEYSTORE_PASSWORD")
        keyPassword = System.getenv("MIRA_KEYSTORE_PASSWORD")
        keyAlias = System.getenv("MIRA_KEY_ALIAS")
    }
    buildFeatures { aidl = true }
    // Lists the translated languages for Android's own per-app language setting.
    androidResources {
        generateLocaleConfig = true
        // Only the languages that Mira itself has. The libraries know many more, and Android would then take Norwegian, say, for a
        // language of Mira's, and show English to someone whose second language is German.
        localeFilters += fileTree("src/main/res").matching { include("values-*/strings.xml") }.files.map { it.parentFile.name.removePrefix("values-") } + listOf("en") + if (System.getenv("MIRA_BUILD") == null) listOf("en-rXA", "ar-rXB") else emptyList()
    }
    buildTypes {
        // Adds two made-up test languages, English (XA) and Arabic (XB); see docs/TRANSLATING.md. Not in what GitHub builds for people.
        // Android runs a debuggable app noticeably slower, and this is also the build people install from GitHub.
        debug { isPseudoLocalesEnabled = System.getenv("MIRA_BUILD") == null; isDebuggable = false }
        // For Google Play, which gets a bundle; see docs/PLAY_STORE.md. The same app, signed with the same key.
        release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("debug") }
    }
    // Google Play would leave out the languages a phone is not set to, and Mira could then not be switched to them.
    bundle { language { enableSplit = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all {
            it.maxHeapSize = "4g" // every Android version is loaded into the same process
            // Two at a time on GitHub, whose machines have the memory for it and stop after half an hour.
            if (System.getenv("CI") != null) it.maxParallelForks = 2
            it.testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            // Only some versions: ./gradlew testDebugUnitTest -Pandroid=26,30
            providers.gradleProperty("android").orNull?.let { v -> it.systemProperty("robolectric.enabledSdks", v) }
        }
    }
    lint {
        abortOnError = true
        // Translations arrive bit by bit, so gaps and leftovers are normal. A wrong placeholder would crash, so that still fails.
        disable += listOf("MissingTranslation", "MissingQuantity", "ImpliedQuantity", "ExtraTranslation", "UnusedQuantity")
        // These follow every call out of a fragment, and every call out of those, over and over, which hardly comes to an end with a page as
        // large as the settings. They are about LiveData, menus and the back button in fragments, and Mira only handles "back" in activities.
        disable += listOf("FragmentLiveDataObserve", "FragmentAddMenuProvider", "FragmentBackPressedCallback")
        error += listOf("StringFormatInvalid", "StringFormatMatches", "StringFormatCount", "HardcodedText")
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.preference:preference-ktx:1.2.1")
    // How Breezy Weather shares the weather with other apps. There are no versions of it yet, so this is the commit that Breezy Weather 6.2 uses.
    implementation("com.github.breezy-weather:breezy-weather-data-sharing-lib:628de1cfd5395e4501da3470e95b1d3fe59ee907")
    if (zoom) implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0") // to answer as Breezy Weather does
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.4.1")
}
