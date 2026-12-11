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
                    // Kotlin/Native links -lcrypt (and -lutil, -lresolv) that the server never calls, and libcrypt.so.1 isn't
                    // installed on Fedora or Arch by default (only libcrypt.so.2): keep only what's used.
                    linkerOpts("--as-needed")
                    linkerOpts("-L${rootProject.layout.buildDirectory.get().asFile}/linux-libs/${target.targetName}")
                    linkTaskProvider.configure { dependsOn(linuxLibs) }
                }
            }
        }
    }

    // Keeps the curl engine's OpenSSL off the system's openssl.cnf, which breaks it on Fedora (the .def says why).
    listOf(linuxX64(), linuxArm64()).forEach { target ->
        target.compilations.getByName("main").cinterops.create("opensslconf") {
            definitionFile.set(file("src/nativeInterop/cinterop/opensslconf.def"))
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
            // A stand-in for Google's token and FCM endpoints.
            implementation(libs.ktor.client.mock)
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

// The schema is pinned: src/commonMain/sqldelight/databases/1.db is version 1 as released, written by generateCommonMainWhspDbSchema.
// A change to the .sq files ships with a numbered migration (1.sqm takes a version 1 database to version 2), and verification fails
// the build when the migrations applied to the newest .db don't give the schema the .sq files declare.
// The server's tests run the migration check too, so nothing that runs them can miss it.
tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest>().configureEach {
    dependsOn("verifySqlDelightMigration")
    // ApiExamplesTest checks protocol/api-examples/ and rewrites it under WHSP_UPDATE_EXAMPLES=1: both are inputs, or Gradle would
    // call the tests up to date after an example was edited, or skip the rewrite asked for.
    inputs.dir(rootProject.file("protocol/api-examples"))
    inputs.property("whspUpdateExamples", providers.environmentVariable("WHSP_UPDATE_EXAMPLES").orElse(""))
}

sqldelight {
    databases {
        create("WhspDb") {
            packageName.set("dev.whsp.server.db")
            schemaOutputDirectory.set(file("src/commonMain/sqldelight/databases"))
            verifyMigrations.set(true)
            // 3.35 for ALTER TABLE ... DROP COLUMN (migrations/7.sqm); the system SQLite a server runs on is newer (Debian 12 has 3.40).
            dialect(libs.sqldelight.sqlite335.dialect)
        }
    }
}
