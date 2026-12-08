package dev.whsp.core

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKString
import platform.posix.F_OK
import platform.posix.access
import platform.posix.fclose
import platform.posix.fgets
import platform.posix.fopen
import platform.posix.getcwd
import kotlin.test.Test

/** The webhook cases on Kotlin/Native, from the repository's `protocol/` (the test runs with the module as its working directory). */
@OptIn(ExperimentalForeignApi::class)
class WebhookCasesTest {
    @Test
    fun `every webhook case reads as the cases file says`() {
        verifyWebhookCases(readText("${repositoryRoot()}/protocol/webhook-cases.json"))
    }

    private fun repositoryRoot(): String {
        var dir = memScoped {
            val buffer = allocArray<ByteVar>(BUFFER)
            getcwd(buffer, BUFFER.convert())?.toKString() ?: error("getcwd failed")
        }
        while (access("$dir/settings.gradle.kts", F_OK) != 0) {
            check(dir.contains('/') && dir != "/") { "no settings.gradle.kts above the working directory" }
            dir = dir.substringBeforeLast('/').ifEmpty { "/" }
        }
        return dir
    }

    private fun readText(path: String): String {
        val file = fopen(path, "r") ?: error("can't open $path")
        try {
            val out = StringBuilder()
            memScoped {
                val buffer = allocArray<ByteVar>(BUFFER)
                while (fgets(buffer, BUFFER, file) != null) out.append(buffer.toKString())
            }
            return out.toString()
        } finally {
            fclose(file)
        }
    }

    private companion object {
        const val BUFFER = 4096
    }
}
