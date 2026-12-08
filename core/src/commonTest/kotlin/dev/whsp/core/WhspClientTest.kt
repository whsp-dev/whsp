package dev.whsp.core

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WhspClientTest {
    @Test
    fun `versions compare part by part as numbers`() {
        assertTrue(Versions.compare("1.10.0", "1.9.3") > 0)
        assertTrue(Versions.compare("1.2.1", "1.3.0") < 0)
        assertEquals(0, Versions.compare("2.0.0", "2.0.0"))
        assertTrue(Versions.isBelow("1.2.1", "1.3.0"))
        assertFalse(Versions.isBelow("1.3.0", "1.3.0"))
        assertFalse(Versions.isBelow("0.0.1", null), "no minimum")
    }

    @Test
    fun `a version is three plain numbers`() {
        listOf("1.3.0", "0.0.0", "10.20.30").forEach { assertTrue(Versions.isValid(it), it) }
        listOf("", "1.3", "1.3.0.1", "1.3.0-beta", "v1.3.0", "01.3.0", " 1.3.0", "1.x.0").forEach { assertFalse(Versions.isValid(it), it) }
    }

    @Test
    fun `the header reads as a platform and a version or not at all`() {
        assertEquals(WhspClient(ClientPlatform.ANDROID, "1.3.0"), WhspClient.parse("android/1.3.0"))
        assertEquals("cli/1.3.0", WhspClient(ClientPlatform.CLI, "1.3.0").header)
        listOf(null, "", "android", "android/", "/1.3.0", "Android/1.3.0", "android/1.3", "android/1.3.0/x", "curl/8.4.0-DEV")
            .forEach { assertNull(WhspClient.parse(it), it) }
        assertFailsWith<IllegalArgumentException> { WhspClient(ClientPlatform.IOS, "1.3") }
    }

    @Test
    fun `a config from before minimums has none and each platform finds its own`() {
        val json = Json { ignoreUnknownKeys = true }
        assertEquals(MinVersions(), json.decodeFromString<ServerPublicConfig>("""{"version":1}""").minVersions)
        val config = json.decodeFromString<ServerPublicConfig>(
            """{"version":1,"min_versions":{"android":"1.3.0","ios":null,"cli":"1.2.0","bridge":null}}""",
        )
        assertEquals("1.3.0", config.minVersions.forPlatform(ClientPlatform.ANDROID))
        assertEquals("1.2.0", config.minVersions.forPlatform(ClientPlatform.CLI))
        assertNull(config.minVersions.forPlatform(ClientPlatform.IOS))
        assertNull(config.minVersions.forPlatform(ClientPlatform.WEB))
    }

    @Test
    fun `a new format waits until android ios and cli minimums all read it`() {
        assertFalse(MinVersions().allRead("1.4.0"), "a server with no minimums keeps the old format")
        assertFalse(MinVersions(android = "1.4.0", cli = "1.4.0").allRead("1.4.0"), "the iPhone's may still be in review")
        assertFalse(MinVersions(android = "1.4.0", ios = "1.3.9", cli = "1.4.0").allRead("1.4.0"))
        assertTrue(MinVersions(android = "1.4.0", ios = "1.10.0", cli = "1.4.2").allRead("1.4.0"))
        assertTrue(MinVersions(android = "1.4.0", ios = "1.4.0", cli = "1.4.0", bridge = null).allRead("1.4.0"), "the bridge writes no vault")
    }
}
