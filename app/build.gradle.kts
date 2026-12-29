// v2026.12.29
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The version comes from the build (VERSION_NAME / VERSION_CODE); a build without them is 0.0.0.
val appVersionName = System.getenv("VERSION_NAME") ?: "0.0.0"
val appVersionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()

android {
    namespace = "art.kquinn.kuephone"
    // The start-up test draws KuePhone's screens on a stand-in phone (Robolectric), so it needs the app's own
    // resources.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { it.setForkEvery(1) }
        }
    }
    compileSdk = 37

    defaultConfig {
        applicationId = "art.kquinn.kuephone"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        // The Kue apps' fixed key (KueVault's), kept locked in the project and unlocked only by the build. It must
        // never change, or a newer KuePhone couldn't go on over an older one. For a store release, Google's store
        // signing is on top.
        create("fixed") {
            storeFile = file("signing/kuevault.jks")
            storePassword = "kuevault-fixed"
            keyAlias = "kuevault"
            keyPassword = "kuevault-fixed"
        }
    }

    // Two ways out: "direct" is the download from GitHub (updates itself); "play" is for the Google Play store, which
    // updates apps itself. A home screen is one of the kinds of app Google Play lets list every app.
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

    // Besides the whole app (for first installs), one half per kind of chip: updates download only their own half, much
    // smaller. The Play bundle is split by the store itself.
    splits {
        abi {
            // The store's bundle is cut up by the store itself, and can't be made while this is on.
            isEnable = gradle.startParameter.taskNames.none { it.contains("bundle") }
            reset()
            include("armeabi-v7a", "arm64-v8a")
            isUniversalApk = true
        }
    }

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
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.08.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    // Whether KuePhone is open, before an update goes on by itself.
    implementation("androidx.lifecycle:lifecycle-process:2.9.4")
    // Whether a page is on the screen (Every.kt).
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:5.5.0")
    implementation("androidx.core:core:1.19.0")
    // Today's steps from Health Connect (part of Android, free).
    implementation("androidx.health.connect:connect-client:1.1.0")
    // The home screen layout is saved as JSON; on a computer (the tests) Android's own copy isn't there.
    testImplementation("org.json:json:20240303")
    testImplementation("junit:junit:4.13.2")
    // The phone's own secure connections, on a computer: for the tests of pairing with Wireless debugging.
    testImplementation("org.conscrypt:conscrypt-openjdk-uber:2.5.2")
    // A stand-in phone for the start-up test.
    testImplementation("org.robolectric:robolectric:4.16")
}

// A failed check prints its own message in the build log, saying what was wrong.
tasks.withType<Test>().configureEach {
    // The stand-in phone for the tests comes from Google's copy of Maven Central, which never turns a busy builder
    // away.
    systemProperty(
        "robolectric.dependency.repo.url",
        "https://maven-central.storage-download.googleapis.com/maven2/",
    )
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
