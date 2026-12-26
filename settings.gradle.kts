pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositories {
        // Breezy Weather's library is nowhere else yet. It is looked for only here, and nothing else is.
        exclusiveContent { forRepository { maven("https://jitpack.io") }; filter { includeGroup("com.github.breezy-weather") } }
        google(); mavenCentral()
    }
}
rootProject.name = "mira-launcher"
include(":app")
