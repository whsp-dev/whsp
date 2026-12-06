plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    listOf(macosArm64(), linuxX64(), linuxArm64()).forEach { target ->
        target.binaries {
            executable {
                baseName = "whsp"
                entryPoint = "dev.whsp.cli.main"
            }
        }
    }

    // The tests run the server in process, and its SQLDelight driver needs the system SQLite, which the server's own build links.
    macosArm64().binaries.configureEach {
        if (this is org.jetbrains.kotlin.gradle.plugin.mpp.TestExecutable) linkerOpts("-lsqlite3")
    }

    applyDefaultHierarchyTemplate()

    sourceSets {
        // Every call to the server is the shared client's (docs/MOBILE.md, decision 11), on each platform's engine. `whsp bridge`
        // listens with Ktor's CIO server, as whsp-server does.
        nativeMain.dependencies {
            implementation(project(":core"))
            implementation(project(":client"))
            implementation(libs.ktor.server.cio)
        }
        // The end-to-end tests run pub and sub against the real server, in process, on a local port.
        nativeTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(project(":server"))
        }
    }

    compilerOptions {
        allWarningsAsErrors.set(true)
        optIn.addAll(
            "kotlinx.cinterop.ExperimentalForeignApi",
            "kotlin.time.ExperimentalTime",
        )
    }
}
