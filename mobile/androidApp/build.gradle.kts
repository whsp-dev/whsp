import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.aboutLibraries)
}

// Release signing from mobile/key.properties (storeFile, storePassword, keyAlias, keyPassword), local only and never in git.
// Without it release builds come out unsigned.
val keystorePropertiesFile: File = file("../key.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.isFile) keystorePropertiesFile.inputStream().use { load(it) }
}

android {
    namespace = "dev.whsp.app"
    // The newest API installed (docs/MOBILE.md, decision 8).
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "dev.whsp.app"
        minSdk = 26
        targetSdk = 37
        // Each upload to Play needs a higher one: fastlane's play_closed passes the next (`-Pwhsp.versionCode`).
        versionCode = providers.gradleProperty("whsp.versionCode").orElse("1").get().toInt()
        // whsp's one version, shared with the CLI: whsp.version in gradle.properties (docs/MOBILE.md, R-A3).
        versionName = providers.gradleProperty("whsp.version").get()
        // The server the app talks to: whsp.dev only (docs/MOBILE.md, decision 1).
        buildConfigField("String", "WHSP_SERVER", "\"https://whsp.dev\"")
        // The build ID About shows: the commit the app was built from, and the build number once releases have one (R-A3).
        buildConfigField("String", "BUILD_ID", "\"${gitCommit()}\"")
        // A version the app claims in place of its own, to try Update whsp against a local server: debug builds only (below).
        buildConfigField("String", "WHSP_CLAIMED_VERSION", "\"\"")
        firebaseResources().forEach { (name, value) -> resValue("string", name, value) }
    }

    signingConfigs {
        if (keystorePropertiesFile.isFile) {
            create("release") {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            // R8 shrinks, optimises and renames the code, and drops resources nothing uses. The libraries bring their own keep
            // rules (kotlinx.serialization keeps each @Serializable class's serializer); proguard-rules.pro holds the app's own.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Debug builds talk to the development server, scripts/dev-server.sh on this machine, which `adb reverse` makes the device's
        // localhost:8080; `-Pwhsp.server=https://whsp.dev` (or any server) for another. Plain HTTP is allowed in debug builds only
        // (src/debug/res/xml).
        debug {
            val server = providers.gradleProperty("whsp.server").orElse("http://localhost:8080").get()
            buildConfigField("String", "WHSP_SERVER", "\"$server\"")
            // And claim an older version, so a server's minimum opens Update whsp (design/force-update.md):
            // `-Pwhsp.claimVersion=0.1.0`. Empty, the default, claims none.
            val claimed = providers.gradleProperty("whsp.claimVersion").orElse("").get()
            buildConfigField("String", "WHSP_CLAIMED_VERSION", "\"$claimed\"")
        }
    }

    buildFeatures {
        buildConfig = true
        resValues = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        warningsAsErrors = true
        abortOnError = true
        checkDependencies = true
        // Versions are pinned on purpose and moved by hand, together (gradle/libs.versions.toml); lint would flag every release.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
    }
}

/**
 * Firebase's settings for the app (docs/MOBILE.md, A6), as the google-services plugin would write them, read from the project's
 * `google-services.json`: kept outside the repository (`-Pwhsp.firebase=<path>`, by default
 * `~/.config/whsp/firebase/google-services.json`). Without it the app builds and runs with no wake-ups.
 */
fun firebaseResources(): Map<String, String> {
    val default = File(System.getProperty("user.home"), ".config/whsp/firebase/google-services.json").path
    val file = File(providers.gradleProperty("whsp.firebase").orElse(default).get())
    if (!file.isFile) return emptyMap()
    @Suppress("UNCHECKED_CAST")
    val json = groovy.json.JsonSlurper().parse(file) as Map<String, Any?>
    val project = json["project_info"] as Map<String, Any?>
    val clients = json["client"] as List<Map<String, Any?>>
    val client = clients.first { client ->
        val info = client["client_info"] as Map<String, Any?>
        (info["android_client_info"] as Map<String, Any?>)["package_name"] == "dev.whsp.app"
    }
    val apiKey = (client["api_key"] as List<Map<String, Any?>>).first()["current_key"] as String
    return mapOf(
        "google_app_id" to ((client["client_info"] as Map<String, Any?>)["mobilesdk_app_id"] as String),
        "google_api_key" to apiKey,
        "gcm_defaultSenderId" to (project["project_number"] as String),
        "project_id" to (project["project_id"] as String),
    )
}

/** The commit being built, short, with `-dirty` when the tree has changes; `unknown` outside a git checkout. */
fun gitCommit(): String {
    val commit = providers.exec {
        commandLine("git", "describe", "--always", "--dirty", "--abbrev=10", "--exclude=*")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
    return commit.ifEmpty { "unknown" }
}

// Installing a debug build points the device's localhost:8080 at this machine's (`adb reverse`), where the development server
// listens (scripts/dev-server.sh), so the debug build's default server answers on an emulator or a phone on USB alike.
val adb = androidComponents.sdkComponents.adb
tasks.matching { it.name == "installDebug" }.configureEach {
    val adbFile = adb
    doLast {
        ProcessBuilder(adbFile.get().asFile.path, "reverse", "tcp:8080", "tcp:8080").inheritIO().start().waitFor()
    }
}

// About's licences (docs/MOBILE.md, A7): every library the app is built with, written to res/raw/aboutlibraries.json on each
// build from the dependencies' own metadata. Offline, so a build never reaches the network for licence texts: those are checked
// into mobile/shared's Compose resources, and the build fails when a library's licence has no text there (../licences.gradle.kts).
aboutLibraries {
    offlineMode = true
    collect { fetchRemoteLicense = false }
    export { excludeFields.addAll("developers", "funding", "scm", "organization") }
}
apply(from = "../licences.gradle.kts")

kotlin {
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}

dependencies {
    implementation(project(":mobile:shared"))
    implementation(libs.androidx.activity.compose)
    implementation(project.dependencies.platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
}
