// v2026.12.25
pluginManagement {
    repositories {
        google()
        // Google's copy of Maven Central, first: the original turns a busy builder away.
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
        gradlePluginPortal()
    }
    val compose: String by settings
    plugins {
        id("org.jetbrains.compose") version compose
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
    }
}

rootProject.name = "KueiPhone"

include(":base", ":app", ":entry")
