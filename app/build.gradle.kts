// v2026.12.31
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The version comes from the build (VERSION_NAME / VERSION_CODE); a build without them is 0.0.0.
val appVersionName = System.getenv("VERSION_NAME") ?: "0.0.0"
val appVersionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()

android {
    namespace = "art.kquinn.kuephotos"
    compileSdk = 37

    defaultConfig {
        applicationId = "art.kquinn.kuephotos"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        // The Kue apps' fixed key (KueVault's), kept locked in the project and unlocked only by the build. It must
        // never change, or a newer KuePhotos couldn't go on over an older one. For a store release, Google's store
        // signing is on top.
        create("fixed") {
            storeFile = file("signing/kuevault.jks")
            storePassword = "kuevault-fixed"
            keyAlias = "kuevault"
            keyPassword = "kuevault-fixed"
        }
    }

    // Two ways out: "direct" is the download from GitHub (updates itself); "play" is for the Google Play store, which
    // updates apps itself. A gallery is one of the kinds of app Google Play lets see every photo.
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
                    // Tables for a kind of locking that nothing here uses.
                    "org/bouncycastle/pqc/**",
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
    // Whether KuePhotos is open, before an update goes on by itself.
    implementation("androidx.lifecycle:lifecycle-process:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:5.5.0")
    implementation("androidx.core:core:1.19.0")
    // Photos and video frames drawn small and fast, as in KueSounds.
    implementation("io.coil-kt.coil3:coil-compose:3.6.0")
    implementation("io.coil-kt.coil3:coil-video:3.6.0")
    // The archive. Google's own sign-in on the phone, asking only for the files KuePhotos makes itself, as in KueVault.
    implementation("com.google.android.gms:play-services-auth:21.6.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    implementation("com.google.code.gson:gson:2.13.1")
    // A shared folder on the home computer, reached the way Windows shares folders (SMB 2 and 3), as in KueVault.
    implementation("com.hierynomus:smbj:0.14.0")
    implementation("org.bouncycastle:bcprov-jdk18on:1.80")
    // Bringing photos in from a folder the person picks (a Shutterfly download, say).
    implementation("androidx.documentfile:documentfile:1.0.1")
    // Reading a photo's date, camera and place from inside it (Android's own copy has known faults on older phones).
    implementation("androidx.exifinterface:exifinterface:1.4.2")
    // Playing videos, as in KueSounds.
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-ui:1.11.1")
    // Cutting a video to length.
    implementation("androidx.media3:media3-transformer:1.11.1")
    // Looking inside photos on the phone itself: things, words and faces. Google Play services has the finders.
    implementation("com.google.android.gms:play-services-mlkit-image-labeling:16.0.8")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
    implementation("com.google.android.gms:play-services-mlkit-face-detection:17.1.0")
    // Then and now: an old photo laid over the camera.
    implementation("androidx.camera:camera-camera2:1.7.0")
    implementation("androidx.camera:camera-lifecycle:1.7.0")
    implementation("androidx.camera:camera-view:1.7.0")
    testImplementation("junit:junit:4.13.2")
}

// A failed check prints its own message in the build log, saying what was wrong.
tasks.withType<Test>().configureEach {
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
