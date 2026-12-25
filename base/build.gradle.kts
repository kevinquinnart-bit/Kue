// v2026.12.25
plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
    id("org.jetbrains.compose")
}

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
                optIn("kotlin.native.runtime.NativeRuntimeApi")
                optIn("kotlinx.cinterop.BetaInteropApi")
                optIn("kotlinx.cinterop.ExperimentalForeignApi")
                optIn("kotlinx.serialization.ExperimentalSerializationApi")
                optIn("kotlinx.serialization.InternalSerializationApi")
                optIn("androidx.compose.ui.ExperimentalComposeUiApi")
                optIn("androidx.compose.ui.InternalComposeUiApi")
            }
        }
        commonMain.dependencies {
            val compose = property("compose")
            api("org.jetbrains.compose.runtime:runtime:$compose")
            api("org.jetbrains.compose.runtime:runtime-saveable:$compose")
            api("org.jetbrains.compose.foundation:foundation:$compose")
            api("org.jetbrains.compose.animation:animation:$compose")
            api("org.jetbrains.compose.ui:ui:$compose")
            api("org.jetbrains.compose.material3:material3:" + property("material3"))
            api("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:" + property("lifecycle"))
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
            api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
        }
    }
}
