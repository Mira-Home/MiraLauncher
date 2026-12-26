pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositories {
        google(); mavenCentral()
        // Breezy Weather's library is nowhere else yet. Nothing but that is looked for here.
        maven("https://jitpack.io") { content { includeGroup("com.github.breezy-weather") } }
    }
}
rootProject.name = "mira-launcher"
include(":app")
