// v2026.12.24
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The version comes from the build (VERSION_NAME / VERSION_CODE); a build without them is 0.0.0.
val appVersionName = System.getenv("VERSION_NAME") ?: "0.0.0"
val appVersionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()

android {
    namespace = "art.kquinn.kuego"
    compileSdk = 37

    defaultConfig {
        applicationId = "art.kquinn.kuego"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        // The Kue apps' fixed key (KueVault's), kept locked in the project and unlocked only by the build. It must
        // never change, or a newer KueGo couldn't go on over an older one. For a store release, Google's store signing
        // is on top.
        create("fixed") {
            storeFile = file("signing/kuevault.jks")
            storePassword = "kuevault-fixed"
            keyAlias = "kuevault"
            keyPassword = "kuevault-fixed"
        }
    }

    // Two ways out: "direct" is the download from GitHub (updates itself); "play" is for the Google Play store, which
    // updates apps itself.
    flavorDimensions += "where"
    productFlavors {
        create("direct") {
            dimension = "where"
            buildConfigField("boolean", "STORE", "false")
        }
        create("play") {
            dimension = "where"
            buildConfigField("boolean", "STORE", "true")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Besides the whole app (for first installs), one half per kind of chip: updates download only their own half, much
    // smaller. The Play bundle is split by the store itself.
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a")
            isUniversalApk = true
        }
    }

    testOptions { unitTests { isIncludeAndroidResources = true } }
    packaging {
        resources {
            excludes +=
                setOf(
                    "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
                    "META-INF/DEPENDENCIES",
                    "META-INF/LICENSE*",
                    "META-INF/NOTICE*",
                )
        }
        // Phones only: the map's parts for computer chips (x86) are left out of the whole app.
        jniLibs { excludes += setOf("lib/x86/**", "lib/x86_64/**") }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.08.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // TfL, the map services, and checking for a newer KueGo.
    implementation("com.squareup.okhttp3:okhttp:5.5.0")
    implementation("androidx.core:core:1.19.0")
    // Settings kept on this phone.
    implementation("com.google.code.gson:gson:2.13.1")
    // The map: MapLibre, free and open source, drawing OpenFreeMap's maps (no key, no charge).
    implementation("org.maplibre.gl:android-sdk:13.8.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.74.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.74.0")
    testImplementation(platform("androidx.compose:compose-bom:2026.08.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// A failed check prints its own message in the build log, saying what was wrong.
tasks.withType<Test>().configureEach {
    if (!project.hasProperty("screens")) exclude("**/FrontPictures*") else { systemProperty("roborazzi.test.record", "true"); forkEvery = 1; ignoreFailures = true }
    maxHeapSize = "3g"
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
