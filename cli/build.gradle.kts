plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
}

// The version 'whsp --version' prints: whsp.version in gradle.properties, the Android app's too (docs/MOBILE.md, R-A3), written
// to build/generated/version as the constant VERSION.
val generateVersion by tasks.registering {
    val version = providers.gradleProperty("whsp.version")
    val out = layout.buildDirectory.dir("generated/version")
    inputs.property("version", version)
    outputs.dir(out)
    doLast {
        val file = out.get().file("dev/whsp/cli/Version.kt").asFile
        file.parentFile.mkdirs()
        file.writeText("package dev.whsp.cli\n\n/** whsp's version, from gradle.properties. */\nconst val VERSION = \"${version.get()}\"\n")
    }
}

kotlin {
    listOf(macosArm64(), linuxX64(), linuxArm64()).forEach { target ->
        target.binaries {
            executable {
                baseName = "whsp"
                entryPoint = "dev.whsp.cli.main"
                // Kotlin/Native links every Linux binary with -lcrypt (and -lutil, -lresolv) that whsp never calls, and
                // libcrypt.so.1 isn't installed on Fedora or Arch by default (only libcrypt.so.2): keep only what's used.
                if (target.konanTarget.family == org.jetbrains.kotlin.konan.target.Family.LINUX) linkerOpts("--as-needed")
            }
            // scripts/dev-server.sh's dev account, signed up as the apps do it: a development tool on the Mac, never shipped.
            if (target.konanTarget.family == org.jetbrains.kotlin.konan.target.Family.OSX) {
                executable("devAccount") {
                    baseName = "whsp-dev-account"
                    entryPoint = "dev.whsp.cli.dev.main"
                }
            }
        }
    }

    // The tests run the server in process, and its SQLDelight driver needs the system SQLite, which the server's own build links:
    // the Mac's, and for Linux Debian's copy from the server's linuxLibs task, linked as the server links it (server/build.gradle.kts).
    // The Linux test binaries run on Linux, a container on a Mac included (R1).
    listOf(macosArm64(), linuxX64(), linuxArm64()).forEach { target ->
        target.binaries.configureEach {
            if (this !is org.jetbrains.kotlin.gradle.plugin.mpp.TestExecutable) return@configureEach
            linkerOpts("-lsqlite3")
            if (target.konanTarget.family == org.jetbrains.kotlin.konan.target.Family.LINUX) {
                linkerOpts("--allow-multiple-definition", "--allow-shlib-undefined")
                linkerOpts("-L${rootProject.layout.buildDirectory.get().asFile}/linux-libs/${target.targetName}")
                linkTaskProvider.configure { dependsOn(":server:linuxLibs") }
            }
        }
    }

    applyDefaultHierarchyTemplate()

    sourceSets {
        // Every call to the server is the shared client's (docs/MOBILE.md, decision 11), on each platform's engine. `whsp bridge`
        // listens with Ktor's CIO server, as whsp-server does.
        nativeMain {
            kotlin.srcDir(generateVersion)
        }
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

// The third-party licences each target's whsp ships with (scripts/dist.sh, scripts/bridge-image.sh), written by
// thirdPartyLicences<Target> to build/licences/<target>/THIRD-PARTY-LICENCES.txt: every library the binary links, from the target's
// resolved dependencies, then the notices and licence texts in licences/.

// The licence of each group of libraries the CLI links. A group that isn't here fails the task: check its licence (the POM, the
// repository) and add it, with its text in licences/ if it is a new one.
val libraryLicences =
    mapOf(
        "co.touchlab" to "Apache-2.0",
        "dev.whyoleg.cryptography" to "Apache-2.0",
        "io.ktor" to "Apache-2.0",
        "org.jetbrains.kotlin" to "Apache-2.0",
        "org.jetbrains.kotlinx" to "Apache-2.0",
    )

// C libraries a dependency links into the binary statically, with their notices in licences/. Ktor's curl engine (Linux) carries
// libcurl, libnghttp2 (HTTP/2), libssl and libcrypto; the crypto provider's prebuilt OpenSSL (Linux) libcrypto. On macOS both use
// the system's (NSURLSession, CryptoKit), which nothing needs to credit. The system's zlib and glibc are linked dynamically.
val bundledLibraries =
    mapOf(
        "io.ktor:ktor-client-curl" to listOf("curl" to "curl", "nghttp2" to "MIT", "OpenSSL" to "Apache-2.0"),
        "dev.whyoleg.cryptography:cryptography-provider-openssl3-prebuilt" to listOf("OpenSSL" to "Apache-2.0"),
    )

// The bundled libraries whose notice already holds their licence's text (curl's licence, nghttp2's MIT).
val noticeHoldsLicence = setOf("curl", "nghttp2")

val licenceTexts = layout.projectDirectory.dir("licences")

listOf("macosArm64", "linuxX64", "linuxArm64").forEach { target ->
    val klibs = configurations.named("${target}CompileKlibraries")
    tasks.register("thirdPartyLicences${target.replaceFirstChar(Char::uppercase)}") {
        group = "distribution"
        description = "Writes the third-party licences of whsp for $target."
        // group:name to version, each library once: the platform's own artifact (kermit-linuxx64) under its common name.
        val modules =
            klibs.flatMap { it.incoming.resolutionResult.rootComponent }.map { root ->
                val found = sortedMapOf<String, String>()
                val seen = mutableSetOf<ResolvedComponentResult>()

                fun walk(component: ResolvedComponentResult) {
                    if (!seen.add(component)) return
                    val id = component.id
                    if (id is ModuleComponentIdentifier) {
                        val name = id.module.removeSuffix("-${target.lowercase()}")
                        found["${id.group}:$name"] = id.version
                    }
                    component.dependencies.filterIsInstance<ResolvedDependencyResult>().forEach { walk(it.selected) }
                }
                walk(root)
                found
            }
        inputs.property("modules", modules)
        inputs.dir(licenceTexts)
        val output = layout.buildDirectory.file("licences/$target/THIRD-PARTY-LICENCES.txt")
        outputs.file(output)
        doLast {
            val libraries = modules.get()
            val unknown = libraries.keys.map { it.substringBefore(':') }.filterNot { it in libraryLicences }.toSortedSet()
            check(unknown.isEmpty()) { "No licence for $unknown in cli/build.gradle.kts (libraryLicences): check it and add it" }
            val bundled = bundledLibraries.filterKeys { it in libraries }.values.flatten().distinct().sortedBy { it.first.lowercase() }
            val texts =
                (libraries.keys.map { libraryLicences.getValue(it.substringBefore(':')) } + bundled.filterNot { it.first in noticeHoldsLicence }.map { it.second })
                    .distinct()
                    .sorted()
            fun file(name: String) = licenceTexts.file(name).asFile.readText().trim()
            val rule = "-".repeat(78)
            val lines =
                buildList {
                    add("Third-party software in whsp ($target)")
                    add("")
                    add("whsp includes the following software, each under the licence named. The notices and licence texts")
                    add("follow the list.")
                    add("")
                    add("Kotlin libraries")
                    libraries.forEach { (module, version) ->
                        add("  $module $version (${libraryLicences.getValue(module.substringBefore(':'))})")
                    }
                    if (bundled.isNotEmpty()) {
                        add("")
                        add("C libraries linked into the binary")
                        bundled.forEach { (name, licence) -> add("  $name ($licence)") }
                    }
                    add("")
                    add(rule)
                    add("Kotlin")
                    add(rule)
                    add("")
                    add(file("kotlin-NOTICE.txt"))
                    bundled.forEach { (name, _) ->
                        add("")
                        add(rule)
                        add(name)
                        add(rule)
                        add("")
                        add(file("${name.lowercase()}.txt"))
                    }
                    texts.forEach { licence ->
                        add("")
                        add(rule)
                        add(licence)
                        add(rule)
                        add("")
                        add(file("$licence.txt"))
                    }
                }
            output.get().asFile.writeText(lines.joinToString("\n", postfix = "\n"))
        }
    }
}

// The tests read protocol/'s cases from the repository (TestSupport.kt): an input, or Gradle would call them up to date after a case
// was edited.
tasks.withType<AbstractTestTask>().configureEach {
    inputs.files(rootProject.fileTree("protocol") { include("*.json") }).withPropertyName("protocol").withPathSensitivity(PathSensitivity.RELATIVE)
}
