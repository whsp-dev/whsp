import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
}

// The one API client the CLI and the app share (docs/MOBILE.md, decision 11). The Android target is built only where an Android SDK
// is found, which settings.gradle.kts says by including the mobile modules; elsewhere the CLI's targets build without one.
val androidSdkFound = rootProject.findProject(":mobile:shared") != null
if (androidSdkFound) apply(plugin = "com.android.kotlin.multiplatform.library")

kotlin {
    // What the CLI builds.
    macosArm64()
    linuxX64()
    linuxArm64()
    // iOS is declared, not developed (docs/MOBILE.md, decision 7): nothing in the checks builds or tests it.
    iosArm64()
    iosSimulatorArm64()

    if (androidSdkFound) {
        extensions.configure<com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget>("android") {
            namespace = "dev.whsp.client"
            compileSdk = 37
            minSdk = 26
            compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
            // The common unit tests run on the JVM too, as the app's host tests do.
            withHostTestBuilder {}
        }
    }

    // The tests run the server in process, and its SQLDelight driver needs the system SQLite, which the server's own build links.
    macosArm64().binaries.configureEach {
        if (this is org.jetbrains.kotlin.gradle.plugin.mpp.TestExecutable) linkerOpts("-lsqlite3")
    }

    // Keeps the curl engine's OpenSSL off the system's openssl.cnf, which breaks it on Fedora (the .def says why).
    listOf(linuxX64(), linuxArm64()).forEach { target ->
        target.compilations.getByName("main").cinterops.create("opensslconf") {
            definitionFile.set(file("src/nativeInterop/cinterop/opensslconf.def"))
        }
    }

    applyDefaultHierarchyTemplate()

    sourceSets {
        commonMain.dependencies {
            api(project(":core"))
            api(libs.ktor.client.core)
            api(libs.kermit)
        }
        // Each platform's own engine: Ktor's CIO client has no TLS on Kotlin/Native, so Darwin on Apple and curl on Linux; OkHttp on
        // Android, for HTTP/2, the system's TLS and its WebSockets.
        appleMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        linuxMain.dependencies {
            implementation(libs.ktor.client.curl)
        }
        if (androidSdkFound) {
            getByName("androidMain").dependencies {
                implementation(libs.ktor.client.okhttp)
            }
            getByName("androidHostTest").dependencies {
                implementation(kotlin("test"))
            }
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        // The end-to-end tests run the real server, in process, on a local port: the test engine has no WebSockets on Kotlin/Native.
        nativeTest.dependencies {
            implementation(project(":server"))
            implementation(libs.ktor.server.cio)
            implementation(libs.ktor.server.websockets)
        }
    }

    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}
