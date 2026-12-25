// v2026.12.25
pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
    val compose: String by settings
    plugins {
        id("org.jetbrains.compose") version compose
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
}

rootProject.name = "KueiPhone"

include(":base", ":app", ":entry")
