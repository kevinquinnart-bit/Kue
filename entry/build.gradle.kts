// v2026.12.25
plugins {
    kotlin("multiplatform")
}

// The few things the iPhone's own side of the app calls, kept apart so that its header holds nothing else.
kotlin {
    listOf(iosArm64(), iosSimulatorArm64(), iosX64()).forEach {
        it.binaries.framework {
            baseName = "KueCode"
            isStatic = true
            binaryOption("bundleId", "art.kquinn.kue.code")
        }
    }
    compilerOptions { suppressWarnings = true }
    sourceSets {
        iosMain.dependencies {
            implementation(project(":app"))
            implementation(project(":base"))
        }
    }
}
