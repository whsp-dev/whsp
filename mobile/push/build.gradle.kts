plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
}

// What the iPhone app's Notification Service Extension runs (docs/IOS.md §2.4): the slim static framework WhspPush, built from
// core and client alone. The extension has little memory and no Compose, so nothing of mobile/shared comes in here; the app
// reaches the same code through mobile/shared, so both read and write the shared keychain items one way.
kotlin {
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "WhspPush"
            isStatic = true
            // For size, as the app's framework is (mobile/shared).
            binaryOption("smallBinary", "true")
        }
    }

    applyDefaultHierarchyTemplate()

    sourceSets {
        commonMain.dependencies {
            api(project(":client"))
        }
        // The tests seal pushes themselves, as the server does, with the library core seals with.
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.cryptography.core)
        }
    }

    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}
