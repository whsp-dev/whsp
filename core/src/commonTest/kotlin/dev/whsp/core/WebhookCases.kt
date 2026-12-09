package dev.whsp.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64
import kotlin.test.assertTrue

// protocol/webhook-cases.json, what every reader of a webhook body passes: core's here, on each platform that can read the file
// (the JVM and macOS), and later the bridge's.

private val casesJson = Json { ignoreUnknownKeys = true }
private val b64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

/** Checks every case in [json] (the cases file's text) reads as it says, failing with all the ones that don't. */
fun verifyWebhookCases(json: String) {
    val cases = casesJson.parseToJsonElement(json).jsonObject.getValue("cases").jsonArray.map { it.jsonObject }
    assertTrue(cases.isNotEmpty(), "no cases")
    val failures = cases.mapNotNull(::checkCase)
    assertTrue(failures.isEmpty(), failures.joinToString("\n"))
}

/** What's wrong with how [case] read, or null when it read as the file says. */
private fun checkCase(case: JsonObject): String? {
    val name = case.getValue("name").jsonPrimitive.content
    val body = case["body_base64"]?.let { b64.decode(it.jsonPrimitive.content) } ?: case.getValue("body").jsonPrimitive.content.encodeToByteArray()
    val contentType = case["content_type"]?.jsonPrimitive?.content
    val template = case["template"]?.jsonPrimitive?.content?.let { checkNotNull(WebhookTemplate.named(it)) { "$name: no template $it" } }
    val headers = case["headers"]?.jsonObject.orEmpty().mapKeys { it.key.lowercase() }.mapValues { it.value.jsonPrimitive.content }
    val result = try {
        WebhookPayload.parse(body, contentType, NOW, template) { headers[it.lowercase()] }
    } catch (e: WebhookPayloadException) {
        val wanted = case["error"] ?: return "$name: refused (${e.field}: ${e.message}) but should read"
        val field = case["field"]?.jsonPrimitive?.content
        return when {
            wanted.jsonPrimitive.content != "bad_payload" -> "$name: the only refusal is bad_payload"
            e.field != field -> "$name: refused naming ${e.field}, not $field"
            else -> null
        }
    }
    if (case["error"] != null) return "$name: read, but should be refused"
    val payload = casesJson.decodeFromJsonElement(NotificationPayload.serializer(), case.getValue("payload"))
    val ttl = case["ttl_seconds"]?.jsonPrimitive?.int
    return when {
        result.payload.via != NotificationPayload.VIA_WEBHOOK -> "$name: via is ${result.payload.via}"
        result.payload.sentAtMs != NOW -> "$name: sent_at_ms isn't the server's clock"
        result.payload.copy(sentAtMs = null, via = null) != payload -> "$name: read as ${result.payload}, not $payload"
        result.ttlSeconds != ttl -> "$name: ttl_seconds ${result.ttlSeconds}, not $ttl"
        else -> null
    }
}

private const val NOW = 1_796_472_000_000L
