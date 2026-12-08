package dev.whsp.core

import java.io.File
import kotlin.test.Test

class WebhookCasesTest {
    @Test
    fun `every webhook case reads as the cases file says`() {
        val root = generateSequence(File(".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").exists() }
            ?: error("no settings.gradle.kts above the working directory")
        verifyWebhookCases(File(root, "protocol/webhook-cases.json").readText())
    }
}
