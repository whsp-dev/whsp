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
 * Reads the body of `POST /v1/hook/{token}` (docs/PROTOCOL.md §3, Webhooks): JSON with the sealed payload's field names, or plain
 * text, which becomes the message's `body`. It's JSON when its `Content-Type` is `application/json`, or when the type is anything
 * but `text/plain` (or absent) and the body, trimmed, parses as a JSON object; `text/plain` is never parsed. It also speaks ntfy's
 * dialect, which most tools that "support ntfy" send: `message` and `click` for `body` and `click_url`, a priority's name, and the
 * `Title`, `Priority`, `Tags`, `Click` and `Message` headers ([NtfyHeaders]), which fill in what the JSON doesn't say. Whatever
 * doesn't fit is a [WebhookPayloadException] naming the field. `protocol/webhook-cases.json` is what it passes.
 */
object WebhookPayload {
    private const val MAX_ACTIONS = 3
    private const val DEFAULT_PRIORITY = 3
    private const val BYTE_ORDER_MARK = "\uFEFF"
    private val json = Json

    /**
     * The message [body] (sent with [contentType], if any) makes, sealed with `via: webhook` and [nowMs] as its `sent_at_ms`.
     * With a [template] (the URL's `?template=`), the body is that service's JSON, read by [WebhookTemplate] instead.
     * [header] looks up a request header by name, case ignored (null: not sent). The caller has already refused a body over
     * [WhspProtocol.MAX_WEBHOOK_BODY_BYTES] ([WhspProtocol.MAX_TEMPLATE_BODY_BYTES] with a template).
     */
    fun parse(body: ByteArray, contentType: String?, nowMs: Long?, template: WebhookTemplate? = null, header: (String) -> String? = { null }): WebhookMessage {
        val text = try {
            // A file saved with a byte order mark (Notepad's UTF-8) and posted as it is starts with one: it isn't part of the text.
            body.decodeToString(throwOnInvalidSequence = true).removePrefix(BYTE_ORDER_MARK)
        } catch (_: CharacterCodingException) {
            refuse(null, "the body isn't UTF-8 text")
        }
        if (template != null) {
            // A service's own JSON, whatever its Content-Type says (diun sends none); ntfy's headers aren't read. GitHub's form
            // setting sends the same JSON as a form's one field, payload=<JSON>.
            // The JSON with its text, also from a form, so a message the template doesn't know comes as the JSON that was sent.
            val (obj, source) = parseObject(text)?.let { it to text }
                ?: formPayload(text)?.let { form -> parseObject(form)?.let { it to form } }
                ?: refuse(null, "the ${template.id} template reads ${template.service}'s JSON, and the body isn't a JSON object")
            val payload = template.read(obj, source, header)
            return WebhookMessage(payload.copy(sentAtMs = nowMs, via = NotificationPayload.VIA_WEBHOOK), ttlSeconds = null)
        }
        val headers = NtfyHeaders.read(header)
        val type = contentType?.substringBefore(';')?.trim()?.lowercase()
        val message = when (type) {
            "application/json" -> fromJson(parseObject(text) ?: refuse(null, "the body is labelled JSON but isn't a JSON object"), headers)
            "text/plain" -> fromText(text, headers)
            else -> parseObject(text)?.let { fromJson(it, headers) } ?: fromText(text, headers)
        }
        return message.copy(payload = message.payload.copy(sentAtMs = nowMs, via = NotificationPayload.VIA_WEBHOOK))
    }

    /** The `payload` field of a form ([text] as `application/x-www-form-urlencoded`), decoded; null when there's none. */
    private fun formPayload(text: String): String? {
        val field = text.trim().split('&').firstOrNull { it.startsWith("payload=") } ?: return null
        return percentDecode(field.removePrefix("payload="))
    }

    /** A form value's text: `+` is a space and `%XX` a byte, the bytes UTF-8; null when an escape or the bytes don't fit. */
    private fun percentDecode(value: String): String? {
        val bytes = ArrayList<Byte>(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            when (c) {
                '+' -> bytes.add(' '.code.toByte())
                '%' -> {
                    val byte =
                        value.substring(i + 1, minOf(i + 3, value.length)).takeIf { hex ->
                            hex.length == 2 &&
                                hex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
                        }?.toInt(HEX)
                            ?: return null
                    bytes.add(byte.toByte())
                    i += 2
                }
                else -> {
                    // A character outside the Basic Multilingual Plane is two chars: encoded alone, each half is invalid.
                    val end = if (c.isHighSurrogate() && i + 1 < value.length && value[i + 1].isLowSurrogate()) i + 2 else i + 1
                    value.substring(i, end).encodeToByteArray().forEach(bytes::add)
                    i = end - 1
                }
            }
            i++
        }
        return try {
            bytes.toByteArray().decodeToString(throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            null
        }
    }

    private const val HEX = 16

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

    /** Plain text: the body, with what ntfy's headers add; a blank body is fine when the headers give a title or a message. */
    private fun fromText(text: String, headers: NtfyHeaders): WebhookMessage {
        val body = text.trimEnd('\n', '\r').takeIf { it.isNotBlank() } ?: headers.message
        if (body == null && headers.title == null) refuse("body", "the body is empty: send text, or JSON with a title or a body")
        val payload = NotificationPayload(
            title = headers.title,
            body = body.orEmpty(),
            priority = headers.priority ?: DEFAULT_PRIORITY,
            tags = headers.tags.orEmpty(),
            clickUrl = headers.clickUrl,
        )
        return WebhookMessage(payload, ttlSeconds = null)
    }

    /** JSON: its own fields first, then ntfy's names for them (`message`, `click`), then the headers. */
    private fun fromJson(obj: JsonObject, headers: NtfyHeaders): WebhookMessage {
        val title = obj.string("title")?.takeIf { it.isNotBlank() } ?: headers.title
        val body = (obj.string("body") ?: obj.string("message"))?.takeIf { it.isNotBlank() } ?: headers.message
        if (title == null && body == null) refuse("body", "a message needs a \"title\" or a \"body\", as a string")
        val tags = obj.present("tags")?.let { element ->
            val list = element as? JsonArray ?: refuse("tags", "\"tags\" is a list of strings")
            list.map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: refuse("tags", "\"tags\" is a list of strings") }
        }
        val clickUrl = obj.url("click_url") ?: obj.url("click") ?: headers.clickUrl
        val actions = obj.present("actions")?.let(::actions)
        val ttlSeconds = obj.int("ttl_seconds", saturate = true)
        val payload = NotificationPayload(
            title = title,
            body = body.orEmpty(),
            priority = obj.present("priority")?.let(::priority) ?: headers.priority ?: DEFAULT_PRIORITY,
            tags = tags ?: headers.tags.orEmpty(),
            clickUrl = clickUrl,
            actions = actions.orEmpty(),
        )
        return WebhookMessage(payload, ttlSeconds)
    }

    /** A priority in JSON: a whole number from 1 to 5, or the same as a string or by its name, as ntfy takes it. */
    private fun priority(element: JsonElement): Int {
        val primitive = element as? JsonPrimitive ?: refuse("priority", PRIORITY_RULE)
        return parsePriority(primitive.content) ?: refuse("priority", PRIORITY_RULE)
    }

    private fun JsonObject.url(name: String): String? = string(name)?.also { if (!isHttpUrl(it)) refuse(name, "\"$name\" is an https or http URL") }

    private fun actions(element: JsonElement): List<NotificationAction> {
        val list = element as? JsonArray ?: refuse("actions", "\"actions\" is a list of {\"label\", \"url\"}")
        if (list.size > MAX_ACTIONS) refuse("actions", "a message has at most $MAX_ACTIONS actions")
        return list.mapNotNull { item ->
            val action = item as? JsonObject ?: refuse("actions", "each action is {\"label\", \"url\"}")
            // ntfy's actions say what they do; only a "view" opens a URL, the one kind a notification here has. The rest are dropped.
            val kind = action.present("action")
            if (kind != null && (kind as? JsonPrimitive)?.content?.lowercase() != "view") return@mapNotNull null
            val label = action.string("label", field = "actions")?.takeIf { it.isNotBlank() }
                ?: refuse("actions", "each action needs a \"label\", as a string")
            val url = action.string("url", field = "actions")?.takeIf(::isHttpUrl)
                ?: refuse("actions", "each action needs a \"url\", an https or http URL")
            NotificationAction(label, url)
        }
    }

    internal fun isHttpUrl(url: String): Boolean {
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

    internal fun refuse(field: String?, message: String): Nothing = throw WebhookPayloadException(field, message)

    internal const val PRIORITY_RULE = "\"priority\" is 1 to 5, or min, low, default, high, max or urgent"

    /** A priority as text: `1` to `5`, or ntfy's names for them; null when it's neither. */
    internal fun parsePriority(text: String): Int? = text.trim().lowercase().let { value ->
        value.toIntOrNull()?.takeIf { it in 1..5 } ?: PRIORITY_NAMES[value]
    }

    private val PRIORITY_NAMES = mapOf("min" to 1, "low" to 2, "default" to 3, "high" to 4, "max" to 5, "urgent" to 5)
}
