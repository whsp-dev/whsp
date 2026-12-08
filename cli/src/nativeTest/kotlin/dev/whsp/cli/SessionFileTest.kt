package dev.whsp.cli

import dev.whsp.client.configureWhsp
import io.ktor.client.HttpClient
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The session file on the real filesystem: where it lives, its modes, and what it refuses. */
class SessionFileTest {
    private val session = Session(
        server = "http://192.168.1.20:8080",
        accountId = "acct",
        email = "alice@example.com",
        deviceName = "laptop",
        token = "whsp_tok_secret-token",
        vaultDataKey = "A".repeat(43),
    )

    @Test
    fun `the file is written 0600 in a 0700 directory and reads back`() = withTempDir { dir ->
        val file = SessionFile("$dir/a/whsp")
        assertNull(file.read())
        file.write(session)
        assertEquals("700".toInt(8), modeOf("$dir/a"))
        assertEquals("700".toInt(8), modeOf("$dir/a/whsp"))
        assertEquals("600".toInt(8), modeOf(file.path))
        assertEquals("alice@example.com", file.read()?.email)

        file.write(Session(session.server, "acct", "bob@example.com", "laptop", session.token, session.vaultDataKey))
        assertEquals("bob@example.com", file.read()?.email, "a second write replaces the first")
        assertTrue(file.delete())
        assertFalse(file.delete())
    }

    @Test
    fun `a file others can read is refused unless logging out`() = withTempDir { dir ->
        val file = SessionFile(dir)
        file.write(session)
        chmodTo(file.path, "644")
        val refused = assertFailsWith<CommandFailure> { file.read() }.message.orEmpty()
        assertTrue(refused.contains("can be read by other users (mode 644)"), refused)
        assertTrue(refused.contains("chmod 600"), refused)
        assertFalse(refused.contains(session.token))
        assertEquals("acct", file.read(strict = false)?.accountId)
    }

    @Test
    fun `a file that is not a session says so without quoting it`() = withTempDir { dir ->
        writeText("$dir/session.json", """{"token":"whsp_tok_leak"}""")
        chmodTo("$dir/session.json", "600")
        val message = assertFailsWith<CommandFailure> { SessionFile(dir).read() }.message.orEmpty()
        assertTrue(message.contains("isn't a whsp session"), message)
        assertFalse(message.contains("leak"))
    }

    @Test
    fun `the directory comes from XDG_CONFIG_HOME else HOME`() {
        assertEquals("/x/whsp/session.json", SessionFile.locate(mapOf("XDG_CONFIG_HOME" to "/x/", "HOME" to "/h")::get).path)
        assertEquals("/h/.config/whsp/session.json", SessionFile.locate(mapOf("XDG_CONFIG_HOME" to "rel", "HOME" to "/h")::get).path)
        assertFailsWith<CommandFailure> { SessionFile.locate(emptyMap<String, String>()::get) }
    }

    @Test
    fun `a session never prints its token or key`() {
        assertEquals("Session(alice@example.com on http://192.168.1.20:8080)", session.toString())
    }

    @Test
    fun `logout deletes the file even when the server cannot be reached and says so`() = withTempDir { dir ->
        runTest {
            SessionFile("$dir/whsp").write(Session("http://relay.invalid", "acct", "alice@example.com", "laptop", session.token, session.vaultDataKey))
            HttpClient { configureWhsp(clientFor(emptyList())) }.use { http ->
                val run = runCli(http, "logout", env = mapOf("XDG_CONFIG_HOME" to dir))
                assertEquals(ExitCode.REFUSED, run.code)
                assertEquals(listOf("Signed out of http://relay.invalid"), run.out)
                assertTrue(run.err.first().startsWith("whsp: this device's token couldn't be revoked: can't reach"), run.err.first())
                assertNull(modeOf("$dir/whsp/session.json"))
            }
        }
    }

    @Test
    fun `commands that need a session say to log in`() = withTempDir { dir ->
        runTest {
            val offline = HttpClient()
            val env = mapOf("XDG_CONFIG_HOME" to dir)
            assertEquals(listOf("whsp: not signed in: run 'whsp login'"), runCli(offline, "whoami", env = env).err)
            assertEquals(listOf("whsp: not signed in: run 'whsp login'"), runCli(offline, "topics", env = env).err)
            val pub = runCli(offline, "pub", "alerts", "hi", env = env)
            assertEquals(ExitCode.USAGE, pub.code)
            assertTrue(pub.err.first().contains("or run 'whsp login' to use your topics by name"), pub.err.first())
        }
    }

    @Test
    fun `shell quoting keeps a url one word`() {
        assertEquals("'https://example.com/a?b=c#d'", shellQuoted("https://example.com/a?b=c#d"))
        assertEquals("'it'\\''s; rm -rf /'", shellQuoted("it's; rm -rf /"))
    }
}
