import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
}

// The Android target is built only where an Android SDK is found, which settings.gradle.kts says by including the mobile modules;
// elsewhere the server's and the CLI's targets build without one.
val androidSdkFound = rootProject.findProject(":mobile:shared") != null
if (androidSdkFound) apply(plugin = "com.android.kotlin.multiplatform.library")

kotlin {
    jvm()
    macosArm64()
    linuxX64()
    linuxArm64()
    iosArm64()
    iosSimulatorArm64()

    if (androidSdkFound) {
        extensions.configure<com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget>("android") {
            namespace = "dev.whsp.core"
            compileSdk = 37
            minSdk = 26
            compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
            // The test vectors on the JVM, as the app's host tests run, and on a device or emulator, on Android's own crypto.
            withHostTestBuilder {}
            withDeviceTestBuilder {}.configure { instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
        }
    }

    applyDefaultHierarchyTemplate()

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.serialization.json)
            implementation(libs.cryptography.core)
            implementation(libs.cryptography.provider.optimal)
        }
        // The vectors' shape and checks (src/testVectors), which every target's tests and the device tests share.
        commonTest {
            kotlin.srcDir("src/testVectors/kotlin")
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.kotlinx.coroutines.test)
            }
        }
        if (androidSdkFound) {
            getByName("androidHostTest").dependencies {
                implementation(kotlin("test"))
            }
            getByName("androidDeviceTest") {
                // The committed vectors go into the test APK as a Java resource, read as the file itself is everywhere else.
                resources.srcDir(rootProject.file("protocol"))
                kotlin.srcDir("src/testVectors/kotlin")
                dependencies {
                    implementation(kotlin("test"))
                    implementation(libs.androidx.test.runner)
                    implementation(libs.kotlinx.coroutines.test)
                }
            }
        }
    }

    compilerOptions {
        allWarningsAsErrors.set(true)
        optIn.addAll(
            "kotlin.io.encoding.ExperimentalEncodingApi",
            "dev.whyoleg.cryptography.DelicateCryptographyApi",
        )
    }
}

// The tests read protocol/'s files from the repository and rewrite the vectors under WHSP_UPDATE_VECTORS=1: both are inputs, or
// Gradle would call the tests up to date after a vector was edited, or skip the rewrite asked for.
tasks.withType<AbstractTestTask>().configureEach {
    inputs.files(rootProject.fileTree("protocol") { include("*.json") }).withPropertyName("protocol").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.property("whspUpdateVectors", providers.environmentVariable("WHSP_UPDATE_VECTORS").orElse(""))
}

// The iOS tests run inside a simulator, which passes on only the variables named SIMCTL_CHILD_*, without the prefix: the vectors'
// path for IosTestVectorsTest.
tasks.withType<KotlinNativeSimulatorTest>().configureEach {
    val vectors = rootProject.file("protocol/test-vectors.json")
    inputs.file(vectors)
    environment("SIMCTL_CHILD_WHSP_TEST_VECTORS", vectors.absolutePath)
}
