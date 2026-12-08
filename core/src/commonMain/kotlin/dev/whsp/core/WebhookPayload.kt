package dev.whsp.core

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What a webhook body becomes: the payload the server seals, and the `ttl_seconds` it asked for (null: the default). */
data class WebhookMessage(val payload: NotificationPayload, val ttlSeconds: Int?)

/**
 * A webhook body the server refuses, `400 bad_payload`: [field] is the JSON field at fault (null when it's the body as a whole), and
 * the message says what to fix, so a sender can.
 */
class WebhookPayloadException(val field: String?, message: String) : IllegalArgumentException(message)

/**
 * Reads the body of `POST /v1/hook/{token}` (docs/PROTOCOL.md §3, Webhooks), strictly: one JSON shape, with the sealed payload's
 * field names, or plain text, which becomes the message's `body`. It's JSON when its `Content-Type` is `application/json`, or when
 * the type is anything but `text/plain` (or absent) and the body, trimmed, parses as a JSON object; `text/plain` is never parsed.
 * Whatever doesn't fit is a [WebhookPayloadException] naming the field. `protocol/webhook-cases.json` is what it passes.
 */
object WebhookPayload {
    private const val MAX_ACTIONS = 3
    private const val DEFAULT_PRIORITY = 3
    private const val BYTE_ORDER_MARK = "\uFEFF"
    private val json = Json

    /**
     * The message [body] (sent with [contentType], if any) makes, sealed with `via: webhook` and [nowMs] as its `sent_at_ms`. The
     * caller has already refused a body over [WhspProtocol.MAX_WEBHOOK_BODY_BYTES].
     */
    fun parse(body: ByteArray, contentType: String?, nowMs: Long?): WebhookMessage {
        val text = try {
            // A file saved with a byte order mark (Notepad's UTF-8) and posted as it is starts with one: it isn't part of the text.
            body.decodeToString(throwOnInvalidSequence = true).removePrefix(BYTE_ORDER_MARK)
        } catch (_: CharacterCodingException) {
            refuse(null, "the body isn't UTF-8 text")
        }
        val type = contentType?.substringBefore(';')?.trim()?.lowercase()
        val message = when (type) {
            "application/json" -> fromJson(parseObject(text) ?: refuse(null, "the body is labelled JSON but isn't a JSON object"))
            "text/plain" -> fromText(text)
            else -> parseObject(text)?.let(::fromJson) ?: fromText(text)
        }
        return message.copy(payload = message.payload.copy(sentAtMs = nowMs, via = NotificationPayload.VIA_WEBHOOK))
    }

    /** [text] as a JSON object, or null when it isn't one. */
    private fun parseObject(text: String): JsonObject? {
        val trimmed = text.trim()
        if (!trimmed.startsWith('{')) return null
        return try {
            json.parseToJsonElement(trimmed) as? JsonObject
        } catch (_: SerializationException) {
            null
        }
    }

    private fun fromText(text: String): WebhookMessage {
        val body = text.trimEnd('\n', '\r')
        if (body.isBlank()) refuse("body", "the body is empty: send text, or JSON with a title or a body")
        return WebhookMessage(NotificationPayload(body = body), ttlSeconds = null)
    }

    private fun fromJson(obj: JsonObject): WebhookMessage {
        val title = obj.string("title")?.takeIf { it.isNotBlank() }
        val body = obj.string("body")?.takeIf { it.isNotBlank() }
        if (title == null && body == null) refuse("body", "a message needs a \"title\" or a \"body\", as a string")
        val priority = obj.int("priority")?.also {
            if (it !in 1..5) refuse("priority", "\"priority\" is a whole number from 1 to 5")
        }
        val tags = obj.present("tags")?.let { element ->
            val list = element as? JsonArray ?: refuse("tags", "\"tags\" is a list of strings")
            list.map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: refuse("tags", "\"tags\" is a list of strings") }
        }
        val clickUrl = obj.string("click_url")?.also { if (!isHttpUrl(it)) refuse("click_url", "\"click_url\" is an https or http URL") }
        val actions = obj.present("actions")?.let(::actions)
        val ttlSeconds = obj.int("ttl_seconds", saturate = true)
        val payload = NotificationPayload(
            title = title,
            body = body.orEmpty(),
            priority = priority ?: DEFAULT_PRIORITY,
            tags = tags.orEmpty(),
            clickUrl = clickUrl,
            actions = actions.orEmpty(),
        )
        return WebhookMessage(payload, ttlSeconds)
    }

    private fun actions(element: JsonElement): List<NotificationAction> {
        val list = element as? JsonArray ?: refuse("actions", "\"actions\" is a list of {\"label\", \"url\"}")
        if (list.size > MAX_ACTIONS) refuse("actions", "a message has at most $MAX_ACTIONS actions")
        return list.map { item ->
            val action = item as? JsonObject ?: refuse("actions", "each action is {\"label\", \"url\"}")
            val label = action.string("label", field = "actions")?.takeIf { it.isNotBlank() }
                ?: refuse("actions", "each action needs a \"label\", as a string")
            val url = action.string("url", field = "actions")?.takeIf(::isHttpUrl)
                ?: refuse("actions", "each action needs a \"url\", an https or http URL")
            NotificationAction(label, url)
        }
    }

    private fun isHttpUrl(url: String): Boolean {
        val lower = url.lowercase()
        val rest = when {
            lower.startsWith("https://") -> url.substring("https://".length)
            lower.startsWith("http://") -> url.substring("http://".length)
            else -> return false
        }
        return rest.isNotEmpty() && rest.none { it.isWhitespace() }
    }

    /** The field's value, with JSON `null` read as absent. */
    private fun JsonObject.present(name: String): JsonElement? = get(name)?.takeIf { it !is JsonNull }

    private fun JsonObject.string(name: String, field: String = name): String? = present(name)?.let {
        (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: refuse(field, "\"$name\" is a string")
    }

    /** A whole number; with [saturate], one past an `Int` is read as the nearest one (a lifetime is shortened, not refused). */
    private fun JsonObject.int(name: String, saturate: Boolean = false): Int? = present(name)?.let {
        val number = (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.content?.takeIf { c -> WHOLE_NUMBER.matches(c) }
        val value = if (saturate) number?.let(::saturatedInt) else number?.toIntOrNull()
        value ?: refuse(name, "\"$name\" is a whole number")
    }

    private fun refuse(field: String?, message: String): Nothing = throw WebhookPayloadException(field, message)
}
