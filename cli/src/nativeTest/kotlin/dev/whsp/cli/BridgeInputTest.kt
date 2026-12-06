package dev.whsp.cli

import dev.whsp.core.NotificationPayload
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** `protocol/bridge-cases.json`, the cases every bridge passes, and `whsp bridge`'s command line. */
class BridgeInputTest {
    private val cases = protocolFile("bridge-cases.json")
    private val key = cases.getValue("publish_key").jsonPrimitive.content

    @Test
    fun `every bridge case reads as the cases file says`() = runBlocking {
        val failures = cases.getValue("cases").jsonArray.map { it.jsonObject }.mapNotNull { case -> check(case) }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    @Test
    fun `a message carries the key's topic id and the bridge's clock`() = runBlocking {
        val message = BridgeInput.parse(BridgeCall("POST", "/$key", { null }, "Hi"), NOW)
        assertEquals(WhspCrypto.deriveTopicIdFromPublic(key), message.topicId)
        assertEquals(key, message.publicKey)
        assertEquals(NOW, message.payload.sentAtMs)
    }

    @Test
    fun `the bridge listens on this machine unless told otherwise`() {
        val request = Bridge.parse(Args.parse(emptyList(), Bridge.OPTIONS, emptySet()), env = { null })
        assertEquals("127.0.0.1", request.host)
        assertEquals(8090, request.port)
        assertEquals(WhspProtocol.DEFAULT_SERVER_URL, request.server.toString())
    }

    @Test
    fun `listen takes an ipv6 address in brackets and refuses a missing port`() {
        val request = Bridge.parse(Args.parse(listOf("--listen", "[::]:9000"), Bridge.OPTIONS, emptySet()), env = { null })
        assertEquals("::", request.host)
        assertEquals(9000, request.port)
        assertFailsWith<UsageException> { Bridge.parse(Args.parse(listOf("--listen", "0.0.0.0"), Bridge.OPTIONS, emptySet()), env = { null }) }
        assertFailsWith<UsageException> { Bridge.parse(Args.parse(listOf("--listen", "0.0.0.0:70000"), Bridge.OPTIONS, emptySet()), env = { null }) }
    }

    /** What's wrong with how [case] read, or null when it read as the file says. */
    private suspend fun check(case: JsonObject): String? {
        val name = case.getValue("name").jsonPrimitive.content
        val request = case.getValue("request").jsonObject
        val headers = request["headers"]?.jsonObject.orEmpty().mapValues { it.value.jsonPrimitive.content }
        val call = BridgeCall(
            method = request.getValue("method").jsonPrimitive.content,
            path = request.getValue("path").jsonPrimitive.content.replace("{key}", key),
            header = { wanted -> headers.entries.firstOrNull { it.key.equals(wanted, ignoreCase = true) }?.value },
            body = request["body"]?.jsonPrimitive?.content.orEmpty().replace("{key}", key),
        )
        val outcome = try {
            BridgeInput.parse(call, NOW)
        } catch (e: BridgeRefusal) {
            val expected = case["error"]?.jsonObject ?: return "$name: refused ${e.status} ${e.code} (${e.message})"
            val wanted = expected.getValue("status").jsonPrimitive.int to expected.getValue("error").jsonPrimitive.content
            return if (wanted == (e.status to e.code)) null else "$name: refused ${e.status} ${e.code}, not ${wanted.first} ${wanted.second}"
        }
        if (case["error"] != null) return "$name: read as a message, not refused"
        val payload = cliJson.decodeFromJsonElement(NotificationPayload.serializer(), case.getValue("payload"))
        val ttl = case["ttl_seconds"]?.jsonPrimitive?.int ?: WhspProtocol.DEFAULT_TTL_SECONDS
        return when {
            outcome.payload.copy(sentAtMs = null) != payload -> "$name: read ${outcome.payload}, not $payload"
            outcome.ttlSeconds != ttl -> "$name: ttl ${outcome.ttlSeconds}, not $ttl"
            else -> null
        }
    }

    private companion object {
        const val NOW = 1_800_000_000_000L
    }
}
