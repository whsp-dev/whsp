pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
    }
}

rootProject.name = "whsp"

include(":core")
include(":client")
include(":server")
include(":cli")

// The Android app (docs/MOBILE.md, decision 9) builds only where an Android SDK is found, the way the Android Gradle plugin finds
// one: ANDROID_HOME, ANDROID_SDK_ROOT, then sdk.dir in local.properties. Elsewhere the server and the CLI build without it.
// scripts/android-sdk.sh looks in the same places, so the checks say when they skip it.
val androidSdk: String? =
    providers.environmentVariable("ANDROID_HOME").orNull?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable("ANDROID_SDK_ROOT").orNull?.takeIf { it.isNotBlank() }
        ?: file("local.properties").takeIf { it.isFile }?.let { local ->
            java.util.Properties().apply { local.inputStream().use { load(it) } }.getProperty("sdk.dir")
        }
if (androidSdk != null && file(androidSdk).isDirectory) {
    include(":mobile:shared")
    // What the iPhone app's Notification Service Extension links (docs/IOS.md §2.4); mobile/shared's iOS side builds on it.
    include(":mobile:push")
    include(":mobile:androidApp")
} else {
    logger.lifecycle("No Android SDK found (ANDROID_HOME, ANDROID_SDK_ROOT or sdk.dir in local.properties): mobile/ is left out.")
}
