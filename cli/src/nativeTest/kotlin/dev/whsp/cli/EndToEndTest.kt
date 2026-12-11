package dev.whsp.cli

import dev.whsp.core.NotificationPayload
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.WhspCrypto
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** `pub` then `sub` against a real whsp server, in process. */
class EndToEndTest {
    @Test
    fun `a message published with the publish key opens with the secret key`() = withRelay { http, relay ->
        val server = relay.url
        val keys = relay.ownedTopic(http)
        val pub = runCli(
            http, "pub", "--server", server, "--title", "Deploy", "--priority", "high", "--tag", "ci",
            "--action", "Logs=https://ci.example.com/1", "Release v1.0 is live",
            env = mapOf(ENV_PUB_KEY to keys.publicKey),
        )
        assertEquals(ExitCode.OK, pub.code, pub.err.joinToString("\n"))
        assertTrue(pub.out.single().startsWith("published "))

        val sub = runCli(http, "sub", "--server", server, "--sec", keys.privateKey, "--once")
        assertEquals(ExitCode.OK, sub.code, sub.err.joinToString("\n"))
        assertEquals(3, sub.out.size)
        // The times are the relay's (formatted "t<epoch ms>" here), so only their places are checked.
        assertTrue(Regex("t\\d+  \\[high] Deploy: Release v1\\.0 is live #ci").matches(sub.out[0]), sub.out[0])
        assertEquals("  [Logs] https://ci.example.com/1", sub.out[1])
        assertTrue(Regex("  expires: t\\d+").matches(sub.out[2]), sub.out[2])
    }

    @Test
    fun `sub replays what is stored then streams new messages until its limit`() = withRelay { http, relay ->
        val server = relay.url
        val keys = relay.ownedTopic(http)
        val env = mapOf(ENV_PUB_KEY to keys.publicKey, ENV_SEC_KEY to keys.privateKey, ENV_SERVER to server)
        assertEquals(ExitCode.OK, runCli(http, "pub", "stored", env = env).code)

        val console = RecordingConsole()
        val run = coroutineScope {
            val sub = async { runCli(http, "sub", "--json", "--limit", "2", env = env, console = console) }
            // Once the stored message is out, the stream is open: the next one can only arrive live.
            withTimeout(10_000) { while (console.out.isEmpty()) delay(10) }
            assertEquals(ExitCode.OK, runCli(http, "pub", "live", env = env).code)
            withTimeout(10_000) { sub.await() }
        }

        assertEquals(ExitCode.OK, run.code, run.err.joinToString("\n"))
        val bodies = run.out.map { Json.parseToJsonElement(it).jsonObject.getValue("body").jsonPrimitive.content }
        assertEquals(listOf("stored", "live"), bodies)
    }

    @Test
    fun `sub reconnects after the server restarts and picks up where it left off`() = withRelay { http, relay ->
        val keys = relay.ownedTopic(http)
        val env = mapOf(ENV_PUB_KEY to keys.publicKey, ENV_SEC_KEY to keys.privateKey, ENV_SERVER to relay.url)
        assertEquals(ExitCode.OK, runCli(http, "pub", "before", env = env).code)

        val console = RecordingConsole()
        val run = coroutineScope {
            val sub = async { runCli(http, "sub", "--json", "--limit", "2", env = env, console = console, sleep = { delay(20) }) }
            withTimeout(10_000) { while (console.out.isEmpty()) delay(10) }
            relay.stop()
            withTimeout(10_000) { while (console.err.isEmpty()) delay(10) }
            relay.start()
            assertEquals(ExitCode.OK, runCli(http, "pub", "after", env = env).code)
            withTimeout(10_000) { sub.await() }
        }

        assertEquals(ExitCode.OK, run.code)
        // The stored message isn't shown twice: the reconnect asks only for what came after it.
        val bodies = run.out.map { Json.parseToJsonElement(it).jsonObject.getValue("body").jsonPrimitive.content }
        assertEquals(listOf("before", "after"), bodies)
        assertTrue(run.err.first().endsWith("; retrying in 1 s"), run.err.first())
    }

    @Test
    fun `a message the key cannot open is skipped with a note`() = withRelay { http, relay ->
        val server = relay.url
        val keys = relay.ownedTopic(http)
        val stranger = WhspCrypto.generateTopicKeyPair()
        val forged = WhspCrypto.seal(stranger.publicKey, NotificationPayload(body = "forged"))
        http.post("$server/v1/topics/${keys.topicId}") {
            setBody(TextContent(cliJson.encodeToString(PublishEnvelope(ciphertext = forged)), ContentType.Application.Json))
        }
        runCli(http, "pub", "--server", server, "--pub", keys.publicKey, "real")

        val sub = runCli(http, "sub", "--server", server, "--sec", keys.privateKey, "--once", "--json")
        assertEquals(ExitCode.OK, sub.code)
        assertEquals(1, sub.out.size)
        assertTrue(sub.out.single().contains("\"body\":\"real\""))
        assertTrue(sub.err.single().contains("doesn't open with this key"), sub.err.joinToString("\n"))
    }

    @Test
    fun `a message with payload fields no client knows yet is shown with the ones it knows`() = withRelay { http, relay ->
        // The shared vector: sealed to the topic vector's key, with `attachments` and `future` beside the known fields.
        val vectors = protocolVectors()
        val keypair = vectors.getValue("topic_vector").jsonObject.getValue("keypair").jsonObject
        val ciphertext = vectors.getValue("unknown_payload_vector").jsonObject.getValue("ciphertext").jsonPrimitive.content
        val secretKey = keypair.getValue("privateKey").jsonPrimitive.content
        val owner = WebAccount.signUp(http, relay.url, email = "vector@example.com")
        owner.registerTopic(keypair.getValue("topicId").jsonPrimitive.content)
        val published = http.post("${relay.url}/v1/topics/${keypair.getValue("topicId").jsonPrimitive.content}") {
            setBody(TextContent(cliJson.encodeToString(PublishEnvelope(ciphertext = ciphertext)), ContentType.Application.Json))
        }
        assertEquals(202, published.status.value)

        val sub = runCli(http, "sub", "--server", relay.url, "--sec", secretKey, "--once", "--json")
        assertEquals(ExitCode.OK, sub.code, sub.err.joinToString("\n"))
        val line = Json.parseToJsonElement(sub.out.single()).jsonObject
        assertEquals("nightly backup finished", line.getValue("body").jsonPrimitive.content)
        assertEquals("Backup", line.getValue("title").jsonPrimitive.content)
        assertFalse(line.containsKey("attachments"), "fields the cli doesn't know aren't shown as if it did")
        assertTrue(sub.err.isEmpty(), sub.err.joinToString("\n"))
    }

    @Test
    fun `stdin is the message when none is given`() = withRelay { http, relay ->
        val server = relay.url
        val keys = relay.ownedTopic(http)
        val env = mapOf(ENV_PUB_KEY to keys.publicKey, ENV_SEC_KEY to keys.privateKey, ENV_SERVER to server)
        assertEquals(ExitCode.OK, runCli(http, "pub", env = env, stdin = "disk 91% full\n").code)
        val sub = runCli(http, "sub", "--once", env = env)
        assertTrue(sub.out.first().endsWith("  disk 91% full"), sub.out.first())
    }

    @Test
    fun `a server refusal prints its message and code and exits one`() = withRelay { http, relay ->
        val server = relay.url
        val keys = relay.ownedTopic(http)
        val run = runCli(http, "pub", "--server", server, "--pub", keys.publicKey, stdin = "x".repeat(60_000))
        assertEquals(ExitCode.REFUSED, run.code)
        assertEquals(listOf("whsp: Ciphertext exceeds 64 KB limit (payload_too_large)"), run.err)
    }

    @Test
    fun `a server that cannot be reached exits one`() = withRelay { http, relay ->
        val server = relay.url
        val keys = WhspCrypto.generateTopicKeyPair()
        val pub = runCli(http, "pub", "--server", "http://relay.invalid", "--pub", keys.publicKey, "hi")
        assertEquals(ExitCode.REFUSED, pub.code)
        assertTrue(pub.err.single().startsWith("whsp: can't reach http://relay.invalid: "), pub.err.single())

        val sub = runCli(http, "sub", "--server", "http://relay.invalid", "--sec", keys.privateKey)
        assertEquals(ExitCode.REFUSED, sub.code)
        assertTrue(sub.err.single().startsWith("whsp: can't reach http://relay.invalid: "), sub.err.single())
    }

    @Test
    fun `a topic no account holds is refused and sub does not retry it`() = withRelay { http, relay ->
        val keys = WhspCrypto.generateTopicKeyPair()
        val pub = runCli(http, "pub", "--server", relay.url, "--pub", keys.publicKey, "hi")
        assertEquals(ExitCode.REFUSED, pub.code)
        assertTrue(pub.err.single().endsWith("(unknown_topic)"), pub.err.single())

        val sub = withTimeout(10_000) { runCli(http, "sub", "--server", relay.url, "--sec", keys.privateKey) }
        assertEquals(ExitCode.REFUSED, sub.code)
        assertTrue(sub.err.single().endsWith("(unknown_topic)"), sub.err.single())
    }
}
