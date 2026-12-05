package dev.whsp.core

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.time.Duration.Companion.minutes

/**
 * The committed vectors on a device or emulator, on Android's own crypto providers: `./gradlew :core:connectedAndroidDeviceTest`
 * with one attached. They're packed into the test APK as a resource (core/build.gradle.kts).
 */
class DeviceTestVectorsTest {
    // Not a backticked sentence like the other tests: a test APK built for API 26 can't hold a class or method name with spaces
    // (DEX before version 040), and the coroutine's class takes the method's name.
    @Test
    fun committedTestVectorsOpenAndDeriveOnAnAndroidDevice() = runTest(timeout = 5.minutes) {
        val json = checkNotNull(javaClass.classLoader?.getResourceAsStream("test-vectors.json")) { "test-vectors.json isn't in the test APK" }
            .bufferedReader()
            .use { it.readText() }
        verifyTestVectors(json)
    }
}
