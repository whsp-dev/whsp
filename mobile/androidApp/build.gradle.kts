plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.aboutLibraries)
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
        versionCode = 1
        versionName = "0.1.0"
        // The server the app talks to: whsp.dev only (docs/MOBILE.md, decision 1).
        buildConfigField("String", "WHSP_SERVER", "\"https://whsp.dev\"")
        // The build ID About shows: the commit the app was built from, and the build number once releases have one (R-A3).
        buildConfigField("String", "BUILD_ID", "\"${gitCommit()}\"")
    }

    buildTypes {
        // Debug builds take any server, for development against a local whsp-server: `-Pwhsp.server=http://10.0.2.2:8080` (the
        // emulator's name for this machine). Plain HTTP is allowed in debug builds only (src/debug/res/xml).
        debug {
            val server = providers.gradleProperty("whsp.server").orElse("https://whsp.dev").get()
            buildConfigField("String", "WHSP_SERVER", "\"$server\"")
        }
    }

    buildFeatures { buildConfig = true }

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

/** The commit being built, short, with `-dirty` when the tree has changes; `unknown` outside a git checkout. */
fun gitCommit(): String {
    val commit = providers.exec {
        commandLine("git", "describe", "--always", "--dirty", "--abbrev=10", "--exclude=*")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
    return commit.ifEmpty { "unknown" }
}

// About's licences (docs/MOBILE.md, A7): every library the app is built with, written to res/raw/aboutlibraries.json on each
// build from the dependencies' own metadata. Offline, so a build never reaches the network for licence texts.
aboutLibraries {
    offlineMode = true
    collect { fetchRemoteLicense = false }
    export { excludeFields.addAll("developers", "funding", "scm", "organization") }
}

kotlin {
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}

dependencies {
    implementation(project(":mobile:shared"))
    implementation(libs.androidx.activity.compose)
}
