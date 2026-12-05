package dev.whsp.cli

import dev.whsp.core.NotificationAction
import dev.whsp.core.WhspCrypto
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** How `pub` and `sub` read their command lines and the environment, before anything is sent. */
class CommandLineTest {
    private suspend fun pub(vararg args: String, env: Map<String, String> = emptyMap(), stdin: String? = null) =
        Publish.parse(Args.parse(args.toList(), Publish.OPTIONS, emptySet()), env::get, FakeInput(stdin), nowMs = 42)

    private suspend fun sub(vararg args: String, env: Map<String, String> = emptyMap()) =
        Subscribe.parse(Args.parse(args.toList(), Subscribe.OPTIONS, Subscribe.FLAGS), env::get)

    private suspend inline fun usageError(block: () -> Unit): String = assertFailsWith<UsageException> { block() }.message.orEmpty()

    @Test
    fun `pub reads every option into the payload`() = runTest {
        val keys = WhspCrypto.generateTopicKeyPair()
        val request = pub(
            "--pub", keys.publicKey, "--title", "Deploy", "--priority", "high", "--tag", "ci,prod", "--tag", " eu ",
            "--click", "https://ci.example.com/1", "--action", "Logs=https://ci.example.com/1/logs", "Release v1.0 is live",
        )
        assertEquals(keys.topicId, request.topicId)
        assertEquals("https://whsp.dev", request.server.http)
        with(request.payload) {
            assertEquals("Deploy", title)
            assertEquals("Release v1.0 is live", body)
            assertEquals(4, priority)
            assertEquals(listOf("ci", "prod", "eu"), tags)
            assertEquals("https://ci.example.com/1", clickUrl)
            assertEquals(listOf(NotificationAction("Logs", "https://ci.example.com/1/logs")), actions)
            assertEquals(42L, sentAtMs)
        }
    }

    @Test
    fun `pub takes its key and server from the environment and the command line wins`() = runTest {
        val env = WhspCrypto.generateTopicKeyPair()
        val flag = WhspCrypto.generateTopicKeyPair()
        val vars = mapOf(ENV_PUB_KEY to env.publicKey, ENV_SERVER to "https://relay.example.com/")

        val fromEnv = pub("hi", env = vars)
        assertEquals(env.topicId, fromEnv.topicId)
        assertEquals("https://relay.example.com", fromEnv.server.http)

        val fromFlags = pub("--pub", flag.publicKey, "--server", "http://192.168.1.20:8080", "hi", env = vars)
        assertEquals(flag.topicId, fromFlags.topicId)
        assertEquals("ws://192.168.1.20:8080", fromFlags.server.ws)
    }

    @Test
    fun `pub reads the message from stdin when none is given`() = runTest {
        val keys = WhspCrypto.generateTopicKeyPair()
        assertEquals("line one\nline two", pub("--pub", keys.publicKey, stdin = "line one\nline two\n").payload.body)
        assertTrue(usageError { pub("--pub", keys.publicKey) }.contains("pipe it in"))
        assertEquals("the message is empty", usageError { pub("--pub", keys.publicKey, stdin = "\n") })
    }

    @Test
    fun `pub without a key says where to put one`() = runTest {
        assertTrue(usageError { pub("hi") }.contains(ENV_PUB_KEY))
    }

    @Test
    fun `pub refuses a secret key and says publishers need only the publish key`() = runTest {
        val keys = WhspCrypto.generateTopicKeyPair()
        assertTrue(usageError { pub("--pub", keys.privateKey, "hi") }.startsWith("that's a secret key"))
        assertTrue(usageError { pub("--pub", "whsp_pub_nope", "hi") }.contains("whsp_pub_"))
    }

    @Test
    fun `pub refuses a message in several arguments`() = runTest {
        val keys = WhspCrypto.generateTopicKeyPair()
        assertTrue(usageError { pub("--pub", keys.publicKey, "two", "words") }.startsWith("quote the message"))
    }

    @Test
    fun `pub takes priorities by number or name and refuses others`() = runTest {
        val keys = WhspCrypto.generateTopicKeyPair()
        assertEquals(1, pub("--pub", keys.publicKey, "--priority", "min", "hi").payload.priority)
        assertEquals(5, pub("--pub", keys.publicKey, "--priority", "urgent", "hi").payload.priority)
        assertEquals(2, pub("--pub", keys.publicKey, "--priority", "2", "hi").payload.priority)
        assertEquals(3, pub("--pub", keys.publicKey, "hi").payload.priority)
        listOf("0", "6", "loud").forEach { assertTrue(usageError { pub("--pub", keys.publicKey, "--priority", it, "hi") }.startsWith("--priority")) }
    }

    @Test
    fun `pub refuses links that are not http and malformed or too many actions`() = runTest {
        val keys = WhspCrypto.generateTopicKeyPair()
        assertTrue(usageError { pub("--pub", keys.publicKey, "--click", "javascript:alert(1)", "hi") }.startsWith("--click"))
        assertTrue(usageError { pub("--pub", keys.publicKey, "--action", "Logs", "hi") }.startsWith("--action takes"))
        assertTrue(usageError { pub("--pub", keys.publicKey, "--action", "=https://example.com", "hi") }.startsWith("--action takes"))
        assertTrue(usageError { pub("--pub", keys.publicKey, "--action", "Logs=file:///etc", "hi") }.startsWith("--action takes an http"))
        val four = (1..4).flatMap { listOf("--action", "A$it=https://example.com/$it") }.toTypedArray()
        assertEquals("at most 3 actions", usageError { pub("--pub", keys.publicKey, *four, "hi") })
    }

    @Test
    fun `a server that is not an http url is a usage error`() = runTest {
        val keys = WhspCrypto.generateTopicKeyPair()
        assertTrue(usageError { pub("--pub", keys.publicKey, "--server", "relay.example.com", "hi") }.startsWith("the server must be"))
        assertTrue(usageError { sub("--sec", keys.privateKey, "--server", "https://") }.startsWith("the server must be"))
    }

    @Test
    fun `sub reads its key limit and flags`() = runTest {
        val keys = WhspCrypto.generateTopicKeyPair()
        val request = sub("--sec", keys.privateKey, "--limit", "2", "--json", "--once")
        assertEquals(keys.topicId, request.topicId)
        assertEquals(2, request.limit)
        assertTrue(request.json)
        assertTrue(request.once)

        val plain = sub(env = mapOf(ENV_SEC_KEY to keys.privateKey))
        assertEquals(keys.topicId, plain.topicId)
        assertNull(plain.limit)
        assertFalse(plain.json)
        assertFalse(plain.once)
    }

    @Test
    fun `sub refuses a publish key a bad limit and a topic name`() = runTest {
        val keys = WhspCrypto.generateTopicKeyPair()
        assertTrue(usageError { sub("--sec", keys.publicKey) }.startsWith("that's a publish key"))
        assertTrue(usageError { sub("--sec", "whsp_sec_AAAA") }.contains("whsp_sec_"))
        listOf("0", "-1", "many").forEach { assertTrue(usageError { sub("--sec", keys.privateKey, "--limit", it) }.startsWith("--limit")) }
        assertTrue(usageError { sub("alerts") }.contains("whsp login"))
        assertTrue(usageError { sub() }.contains(ENV_SEC_KEY))
    }

    @Test
    fun `reconnects back off from one second to thirty`() {
        assertEquals(listOf(1000L, 2000L, 4000L, 8000L, 16000L, 30000L, 30000L), (1..7).map(Subscribe::backoffMs))
    }
}
