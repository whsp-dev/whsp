plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.sqldelight)
}

// SQLDelight's native driver links the system SQLite, which a Mac has no copy of for Linux: scripts/linux-libs.sh fetches
// Debian's libsqlite3 for each Linux target, and linking waits for it.
val linuxLibs = tasks.register<Exec>("linuxLibs") {
    commandLine(rootProject.file("scripts/linux-libs.sh").path)
    outputs.dir(rootProject.layout.buildDirectory.dir("linux-libs"))
}

kotlin {
    listOf(macosArm64(), linuxX64(), linuxArm64()).forEach { target ->
        target.binaries {
            executable {
                baseName = "whsp-server"
                entryPoint = "dev.whsp.server.main"
                if (target.konanTarget.family == org.jetbrains.kotlin.konan.target.Family.LINUX) {
                    // libcrypto can arrive twice (the crypto provider's and libcurl's), the same build both times.
                    linkerOpts("--allow-multiple-definition")
                    // Debian 12's SQLite needs glibc 2.34, newer than the toolchain's sysroot knows; the host has it.
                    linkerOpts("--allow-shlib-undefined")
                    linkerOpts("-L${rootProject.layout.buildDirectory.get().asFile}/linux-libs/${target.targetName}")
                    linkTaskProvider.configure { dependsOn(linuxLibs) }
                }
            }
        }
    }

    applyDefaultHierarchyTemplate()

    sourceSets {
        nativeMain.dependencies {
            implementation(project(":core"))
            implementation(libs.cryptography.core)
            implementation(libs.cryptography.provider.optimal)
            implementation(libs.ktor.server.cio)
            implementation(libs.ktor.server.websockets)
            implementation(libs.ktor.server.content.negotiation)
            implementation(libs.ktor.server.status.pages)
            implementation(libs.ktor.server.cors)
            implementation(libs.ktor.serialization.kotlinx.json)
            implementation(libs.sqldelight.native.driver)
            implementation(libs.kermit)
        }
        // Outgoing HTTPS (Turnstile check): Ktor's CIO client has no TLS on Kotlin/Native, so Darwin on a Mac, curl on Linux.
        appleMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        linuxMain.dependencies {
            implementation(libs.ktor.client.curl)
        }
        nativeTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.server.test.host)
            implementation(libs.ktor.client.content.negotiation)
        }
    }

    compilerOptions {
        allWarningsAsErrors.set(true)
        optIn.addAll(
            "kotlinx.cinterop.ExperimentalForeignApi",
            "kotlin.io.encoding.ExperimentalEncodingApi",
            "kotlin.time.ExperimentalTime",
        )
    }
}

sqldelight {
    databases {
        create("WhspDb") {
            packageName.set("dev.whsp.server.db")
        }
    }
}
