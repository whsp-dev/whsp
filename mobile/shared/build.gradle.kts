import com.mikepenz.aboutlibraries.plugin.AboutLibrariesTask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.roborazzi)
    alias(libs.plugins.sqldelight)
    alias(libs.plugins.aboutLibrariesMultiplatform)
}

kotlin {
    android {
        namespace = "dev.whsp.shared"
        compileSdk {
            version = release(37) { minorApiLevel = 1 }
        }
        minSdk = 26
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        androidResources { enable = true }
        // The screenshot tests run on the JVM under Robolectric, which needs the merged resources (the fonts) to draw.
        withHostTestBuilder {}.configure { isIncludeAndroidResources = true }
        // What only a device has, the Android Keystore above all: `connectedAndroidDeviceTest` on an emulator or phone.
        withDeviceTestBuilder {}.configure { instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
    }

    // The iPhone app (docs/IOS.md): this module as the static framework WhspShared, which mobile/iosApp's build phase builds and
    // embeds (embedAndSignAppleFrameworkForXcode). Swift calls MainViewController() and startWhsp(...) (iosMain, dev.whsp.ios).
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "WhspShared"
            isStatic = true
            // Compiled for size rather than speed (experimental in Kotlin): megabytes off the installed app.
            binaryOption("smallBinary", "true")
            // The keychain items and notification text the app shares with its extension (mobile/push), under their own names in
            // Swift: the app's XCTests read them as the extension does.
            export(project(":mobile:push"))
        }
    }

    applyDefaultHierarchyTemplate()

    sourceSets {
        commonMain.dependencies {
            api(libs.compose.runtime)
            api(libs.compose.foundation)
            api(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.unstyled)
            implementation(libs.calf.permissions.notifications)
            implementation(libs.lifecycle.viewmodel.compose)
            implementation(libs.lifecycle.viewmodel.savedstate)
            implementation(libs.lifecycle.runtime.compose)
            implementation(libs.navigation3.ui)
            implementation(libs.lifecycle.viewmodel.navigation3)
            api(project(":client"))
            api(libs.koin.core)
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)
        }
        androidMain.dependencies {
            api(libs.koin.android)
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.window)
            implementation(libs.androidx.webkit)
            implementation(libs.androidx.browser)
            implementation(libs.sqldelight.android.driver)
        }
        getByName("androidHostTest").dependencies {
            implementation(kotlin("test"))
            implementation(libs.junit)
            implementation(libs.robolectric)
            implementation(libs.roborazzi)
            implementation(libs.roborazzi.compose)
            implementation(libs.compose.ui.test.junit4)
            implementation(libs.compose.ui.test.manifest)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.koin.test)
            implementation(libs.ktor.client.mock)
            implementation(libs.sqldelight.sqlite.driver)
        }
        iosMain.dependencies {
            api(project(":mobile:push"))
            implementation(libs.sqldelight.native.driver)
        }
        getByName("androidDeviceTest").dependencies {
            implementation(kotlin("test"))
            implementation(libs.androidx.test.runner)
            implementation(libs.kotlinx.coroutines.test)
        }
    }

    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}

// About's licences on iOS: every library the iOS app is built with, listed by the AboutLibraries plugin in the format Android's
// About reads. Android keeps its own list (mobile/androidApp/build.gradle.kts, into res/raw): that app also carries Firebase, which
// this module doesn't. Offline, as Android's, and checked against the licence texts as Android's is (../licences.gradle.kts).
aboutLibraries {
    offlineMode = true
    collect { fetchRemoteLicense = false }
    export { excludeFields.addAll("developers", "funding", "scm", "organization") }
}
apply(from = "../licences.gradle.kts")

val iosLicences: TaskProvider<AboutLibrariesTask> = tasks.named<AboutLibrariesTask>("exportLibraryDefinitionsIosArm64") {
    // The plugin's variant for a target is its name, which matches no configuration here; iosMain's classpath holds the same
    // libraries (commonMain's and iOS's own), under their multiplatform names.
    variant.set("metadataIosMain")
    configureOutputFile(layout.buildDirectory.file("generated/licences/files/aboutlibraries.json"))
    // Again with the variant above: the plugin's own call collected the configurations for the target's name, which are none.
    configure()
}

// The plugin also offers this module's Android resources a list; Android's About reads the app's own, so this one is off.
tasks.matching { it.name == "prepareLibraryDefinitionsAndroidMain" }.configureEach { enabled = false }

compose.resources {
    publicResClass = false
    packageOfResClass = "dev.whsp.ui.resources"
    // iOS's About reads files/aboutlibraries.json from here (LicenceSource in dev.whsp.ios), written on each build (above).
    customDirectory("iosMain", iosLicences.map { layout.buildDirectory.dir("generated/licences").get() })
}

// The ciphertext cache (docs/MOBILE.md, decision 5; A3). Its schema is pinned as the server's is:
// src/commonMain/sqldelight/databases/1.db is version 1, written by generateCommonMainCacheDbSchema and never regenerated. A change
// to Cache.sq ships with a numbered migration (1.sqm takes version 1 to 2), which the drivers run on the phone's own copy, so its
// read flags survive; verification fails the build when the migrations applied to the newest .db don't give the schema Cache.sq
// declares. The unit tests run it first, so nothing that runs them can miss it.
sqldelight {
    databases {
        create("CacheDb") {
            packageName.set("dev.whsp.cache")
            schemaOutputDirectory.set(file("src/commonMain/sqldelight/databases"))
            verifyMigrations.set(true)
        }
    }
}

tasks.withType<Test>().configureEach {
    dependsOn("verifySqlDelightMigration")
    // The store listing's screenshots (dev.whsp.ui.store, docs/MOBILE.md R-A4) are drawn, never checked: their images stay local,
    // so a verify on a fresh clone would have nothing to compare them with. They run only when recording.
    if (providers.gradleProperty("roborazzi.test.record").orNull != "true") {
        filter { excludeTestsMatching("dev.whsp.ui.store.*") }
    }
}

roborazzi {
    outputDir.set(file("src/androidHostTest/screenshots"))
}
