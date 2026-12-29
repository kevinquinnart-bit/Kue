// v2026.12.29
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The version comes from the build (VERSION_NAME / VERSION_CODE); a build without them is 0.0.0.
val appVersionName = System.getenv("VERSION_NAME") ?: "0.0.0"
val appVersionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()

android {
    namespace = "art.kquinn.kuevault"
    compileSdk = 37

    defaultConfig {
        applicationId = "art.kquinn.kuevault"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        // One fixed key, kept locked in the project and unlocked only by the build. Google's sign-in knows the
        // app by this key, so it must never change. For a store release, Google's own store signing is used on top.
        create("fixed") {
            storeFile = file("signing/kuevault.jks")
            storePassword = "kuevault-fixed"
            keyAlias = "kuevault"
            keyPassword = "kuevault-fixed"
        }
    }

    // Two ways out: "direct" is the download from GitHub (updates itself, backs up every photo on the phone);
    // "play" is for the Google Play store, which updates apps itself and allows broad photo access only to some
    // apps, so there the person picks which photos and videos to back up.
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

// The download is for phones: the parts for computer chips (x86) are left out of the whole app. The store's keeps them.
androidComponents {
    onVariants(selector().withFlavor("where" to "direct")) {
        it.packaging.jniLibs.excludes.addAll("lib/x86/**", "lib/x86_64/**")
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.08.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    // Whether KueVault is open, before an update goes on by itself.
    implementation("androidx.lifecycle:lifecycle-process:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    // Google's own sign-in on the phone. KueVault asks only for the files it makes itself.
    implementation("com.google.android.gms:play-services-auth:21.6.0")
    implementation("com.squareup.okhttp3:okhttp:5.5.0")
    implementation("com.google.code.gson:gson:2.13.1")
    implementation("androidx.core:core:1.19.0")
    // A shared folder on the home computer, reached the way Windows shares folders (SMB 2 and 3).
    implementation("com.hierynomus:smbj:0.14.0")
    implementation("org.bouncycastle:bcprov-jdk18on:1.80")
    // My things: Google's page scanner (runs in Google Play services, finds and flattens the page), and reading
    // words and barcodes off pictures, all on the phone.
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    // Reading a manual's words out of its PDF, on the phone.
    // It brings an older Bouncy Castle for locked PDFs; the newer one already in KueVault does that job.
    implementation("com.tom-roush:pdfbox-android:2.0.27.0") { exclude(group = "org.bouncycastle") }
    // Mail: reading Gmail the way mail programs do (IMAP), and reading emails. Java mail's own Android build.
    implementation("com.sun.mail:android-mail:1.6.8")
    implementation("com.sun.mail:android-activation:1.6.8")
    // The daily warranty check.
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    testImplementation("junit:junit:4.13.2")
    // A real mail server run inside the tests, so Mail's archive is checked against IMAP, not a stand-in.
    testImplementation("com.icegreen:greenmail:1.6.15") {
        exclude(group = "com.sun.mail")
        exclude(group = "javax.activation")
    }
}

// A failed check prints its own message in the build log, saying what was wrong.
tasks.withType<Test>().configureEach {
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
