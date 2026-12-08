pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google(); mavenCentral()
        // Astronomy Engine's Kotlin edition is published only through JitPack; held to that one group.
        maven { url = uri("https://jitpack.io"); content { includeGroup("io.github.cosinekitty") } }
    }
}
rootProject.name = "glass"
include(":core", ":app")
