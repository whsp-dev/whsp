import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.roborazzi)
    alias(libs.plugins.sqldelight)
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

    // iOS is declared, not developed (docs/MOBILE.md, decision 7): nothing in the checks builds or tests it.
    iosArm64()
    iosSimulatorArm64()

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

compose.resources {
    publicResClass = false
    packageOfResClass = "dev.whsp.ui.resources"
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
}

roborazzi {
    outputDir.set(file("src/androidHostTest/screenshots"))
}
