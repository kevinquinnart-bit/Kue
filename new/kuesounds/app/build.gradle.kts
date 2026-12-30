// v2026.12.29
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The version comes from the build (VERSION_NAME / VERSION_CODE); a build without them is 0.0.0.
val appVersionName = System.getenv("VERSION_NAME") ?: "0.0.0"
val appVersionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()

android {
    namespace = "art.kquinn.kuesounds"
    compileSdk = 37

    defaultConfig {
        applicationId = "art.kquinn.kuesounds"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        // One fixed key, kept with the project, so every build installs over the one before it.
        // Google's sign-in knows the app by this key, so it must never change.
        create("fixed") {
            storeFile = file("signing/kuesounds.jks")
            storePassword = "kuetv-fixed"
            keyAlias = "kuetv"
            keyPassword = "kuetv-fixed"
        }
    }

    buildTypes {
        release {
            // Unused library code and pictures taken out, and the way through the rest made shorter
            // (proguard-rules.pro).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("fixed")
        }
        debug {
            signingConfig = signingConfigs.getByName("fixed")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The libraries' words in the languages the app isn't written in are left out.
    androidResources { localeFilters += "en" }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // The screen pictures run the app's screens on the computer, which needs the app's own pictures and words.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.08.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    // Whether KueSounds is open, before an update goes on by itself.
    implementation("androidx.lifecycle:lifecycle-process:2.9.4")
    // Whether a page is on the screen (Every.kt).
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    // Google's own sign-in on the phone, which can read the whole music Drive.
    implementation("com.google.android.gms:play-services-auth:21.6.0")
    // The music player, and the part that keeps playing with the screen off and shows on the lock screen.
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-session:1.11.1")
    // Casting to a TV or speaker (Google Cast).
    implementation("androidx.media3:media3-cast:1.11.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.11.1")
    // Smaller copies of songs saved to the phone.
    implementation("androidx.media3:media3-transformer:1.11.1")
    implementation("com.squareup.okhttp3:okhttp:5.5.0")
    implementation("com.google.code.gson:gson:2.13.1")
    // Dropbox sign-in and its pass renewing itself.
    implementation("com.dropbox.core:dropbox-core-sdk:8.0.2")
    implementation("com.dropbox.core:dropbox-android-sdk:8.0.2")
    // Syncing, backing up and downloading by itself every so often, with KueSounds closed.
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("io.coil-kt.coil3:coil-compose:3.6.0")
    // Pictures from the internet (Deezer, Apple, Shazam covers in Choose the cover and Name that song). Coil 3 loads
    // only files on the phone without this, and those covers would be empty boxes.
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.0")
    implementation("androidx.core:core:1.19.0")
    // Writing the right cover and album details into the music files themselves.
    implementation("net.jthink:jaudiotagger:3.0.1")
    // Spotify's own kit for driving the Spotify app (https://github.com/spotify/android-sdk, Apache 2.0).
    implementation(files("libs/spotify-app-remote-release-0.8.0.aar"))
    testImplementation("junit:junit:4.13.2")
    // The screen pictures (the ScreensTest files): the screens drawn on the computer as a phone would draw them.
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.74.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.74.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.test.ext:junit:1.2.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// A failed check prints its own message in the build log, saying what was wrong.
tasks.withType<Test>().configureEach {
    // The stand-in phone for the tests comes from Google's copy of Maven Central, which never turns a busy builder
    // away.
    systemProperty(
        "robolectric.dependency.repo.url",
        "https://maven-central.storage-download.googleapis.com/maven2/",
    )
    // The screen pictures run on their own, after the app is out (-Pscreens), so they never hold a build up.
    if (!project.hasProperty("screens")) exclude("**/*ScreensTest*")
    // Saves the pictures (Roborazzi's own record setting, given straight to the tests).
    if (project.hasProperty("screens")) systemProperty("roborazzi.test.record", "true")
    // Each picture in a fresh run of its own: the drawing engine on the computer can stop a run outright now and then
    // ("Class not found: java/nio/FloatBuffer"), and then only that one picture is lost.
    if (project.hasProperty("screens")) {
        forkEvery = 1
        ignoreFailures = true
        testLogging { events("started", "passed", "failed", "skipped") }
    }
    maxHeapSize = "3g"
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
