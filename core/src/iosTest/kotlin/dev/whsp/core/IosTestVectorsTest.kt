package dev.whsp.core

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfFile
import kotlin.test.Test
import kotlin.test.assertNotNull

/**
 * The committed vectors on iOS, with Apple's providers (CryptoKit and CommonCrypto) on a simulator. The test runs inside the
 * simulator, so it gets the file's path from Gradle (`WHSP_TEST_VECTORS`, in core/build.gradle.kts) rather than looking for it.
 */
class IosTestVectorsTest {
    @OptIn(ExperimentalForeignApi::class) // stringWithContentsOfFile's error out-parameter, passed as null
    @Test
    fun `the committed test vectors open and derive on ios`() = runTest {
        val path = assertNotNull(NSProcessInfo.processInfo.environment["WHSP_TEST_VECTORS"] as String?, "WHSP_TEST_VECTORS")
        val text = assertNotNull(NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null), path)
        verifyTestVectors(text)
    }
}
