package dev.whsp.core

import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test

/** The committed vectors on `core`'s Android build, run on the JVM; [DeviceTestVectorsTest] runs them on Android's own crypto. */
class AndroidTestVectorsTest {
    @Test
    fun `the committed test vectors open and derive on the android build`() = runTest {
        val root = generateSequence(File(".").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        verifyTestVectors(File(root, "protocol/test-vectors.json").readText())
    }
}
