// v2026.12.25
plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
    id("org.jetbrains.compose")
}

// The app's own code, made ready for the iPhone by port/port.py.
val made = rootProject.layout.projectDirectory.dir("made/" + property("app"))

kotlin {
    if (property("x64") == "true") iosX64()
    else {
        iosArm64()
        iosSimulatorArm64()
    }
    compilerOptions { suppressWarnings = true }
    sourceSets {
        all {
            languageSettings {
                optIn("kotlin.concurrent.atomics.ExperimentalAtomicApi")
                optIn("kotlin.experimental.ExperimentalNativeApi")
                optIn("kotlinx.cinterop.BetaInteropApi")
                optIn("kotlinx.cinterop.ExperimentalForeignApi")
                optIn("kotlinx.coroutines.DelicateCoroutinesApi")
                optIn("kotlinx.coroutines.ExperimentalCoroutinesApi")
                optIn("androidx.compose.foundation.ExperimentalFoundationApi")
                optIn("androidx.compose.foundation.layout.ExperimentalLayoutApi")
                optIn("androidx.compose.material3.ExperimentalMaterial3Api")
                optIn("androidx.compose.ui.ExperimentalComposeUiApi")
            }
        }
        iosMain {
            kotlin.srcDir(made.dir("kotlin"))
            dependencies { implementation(project(":base")) }
        }
    }
}
