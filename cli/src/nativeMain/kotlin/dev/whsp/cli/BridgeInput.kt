package dev.whsp.cli

import dev.whsp.core.NotificationAction
import dev.whsp.core.NotificationPayload
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.parseQueryString
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** A request as it reached the bridge: [path] with its query string, a header by name in any case, and the body as text. */
class BridgeCall(val method: String, val path: String, val header: (String) -> String?, val body: String)

/** What a request becomes: the publish key and its topic id, the payload to seal, and how long the relay keeps it. */
class BridgeMessage(val publicKey: String, val topicId: String, val payload: NotificationPayload, val ttlSeconds: Int)

/** A request the bridge turns down, answered with [status] and `{"error": code, "message": …}` like the relay's own refusals. */
class BridgeRefusal(val status: Int, val code: String, message: String, val allow: String? = null) : Exception(message)

/**
 * Reads ntfy's publishing format (docs/BRIDGE.md): a plain body to `/<key>` with its options in headers or query parameters, the
 * same to `/<key>/publish` (`/send`, `/trigger`) by GET, or JSON to `/` naming the key as its `topic`. The publish key stands
 * where ntfy has a topic name. What whsp can't show (attachments, icons, e-mail, scheduled delivery, markdown, and actions other
 * than `view`) is left out, so a message meant for ntfy still arrives. `protocol/bridge-cases.json` is what every bridge passes.
 */
object BridgeInput {
    /** What ntfy sends when a request carries no message at all, so a bare trigger still says something. */
    const val TRIGGERED = "triggered"

    private val WRITE = listOf("POST", "PUT")
    private val READ_OR_WRITE = listOf("GET") + WRITE
    private val PUBLISH_PATHS = setOf("publish", "send", "trigger")
    private val ACTION_KINDS = setOf("view", "broadcast", "http", "copy")
    private const val MAX_ACTIONS = 3

    private val MESSAGE = listOf("x-message", "message", "m")
    private val TITLE = listOf("x-title", "title", "t")
    private val PRIORITY = listOf("x-priority", "priority", "prio", "p")
    private val TAGS = listOf("x-tags", "tags", "tag", "ta")
    private val CLICK = listOf("x-click", "click")
    private val ACTIONS = listOf("x-actions", "actions", "action")
    private val TTL = listOf("x-ttl", "ttl")

    /** A browser's own `Priority` header (RFC 9218, `u=0, i`), which a page's fetch sends whether it means to or not. */
    private val HTTP_PRIORITY = Regex("""^u=\d""")

    /** An action's named field, `label=Logs`, told apart from a URL that has an `=` in its query. */
    private val NAMED_FIELD = Regex("""^[A-Za-z][A-Za-z0-9._-]*=""")

    private val TTL_UNITS = mapOf('h' to 60 * 60, 'd' to 24 * 60 * 60)

    suspend fun parse(call: BridgeCall, nowMs: Long): BridgeMessage {
        val segments = call.path.substringBefore('?').split('/').filter { it.isNotEmpty() }
        val params = Params(call.header, parseQueryString(call.path.substringAfter('?', "")))
        val method = call.method.uppercase()
        return when {
            segments.isEmpty() -> {
                allow(method, WRITE)
                fromJson(call.body, nowMs)
            }
            segments.size == 1 -> {
                allow(method, WRITE)
                fromParams(segments[0], params, call.body, nowMs)
            }
            segments.size == 2 && segments[1] in PUBLISH_PATHS -> {
                allow(method, READ_OR_WRITE)
                fromParams(segments[0], params, call.body, nowMs)
            }
            else -> throw BridgeRefusal(
                HttpStatusCode.NotFound.value,
                "not_found",
                "the bridge takes /<publish key>, /<publish key>/publish, or JSON to / (docs/BRIDGE.md)",
            )
        }
    }

    private suspend fun fromParams(keyText: String, params: Params, body: String, nowMs: Long): BridgeMessage {
        val key = publishKey(keyText)
        val payload = NotificationPayload(
            title = params[TITLE],
            body = body.trimEnd('\n', '\r').takeIf { it.isNotBlank() } ?: params[MESSAGE] ?: TRIGGERED,
            priority = params.get(PRIORITY) { !HTTP_PRIORITY.containsMatchIn(it) }?.let(::priority) ?: Priority.DEFAULT,
            tags = params[TAGS]?.let(::tags).orEmpty(),
            clickUrl = params[CLICK]?.let(::httpOrNull),
            actions = params[ACTIONS]?.let(::actionsText).orEmpty(),
            sentAtMs = nowMs,
        )
        return BridgeMessage(key.first, key.second, payload, params[TTL]?.let(::ttl) ?: WhspProtocol.DEFAULT_TTL_SECONDS)
    }

    private suspend fun fromJson(body: String, nowMs: Long): BridgeMessage {
        val json = try {
            cliJson.parseToJsonElement(body)
        } catch (_: SerializationException) {
            throw badRequest("the body isn't JSON: publish JSON to /, or a plain message to /<publish key>")
        }
        if (json !is JsonObject) throw badRequest("the body must be a JSON object")
        val key = publishKey(json.text("topic") ?: throw badKey("name the topic's publish key as \"topic\""))
        val payload = NotificationPayload(
            title = json.text("title")?.takeIf { it.isNotBlank() },
            body = json.text("message")?.takeIf { it.isNotBlank() } ?: TRIGGERED,
            priority = json["priority"]?.let(::jsonPriority) ?: Priority.DEFAULT,
            tags = json["tags"]?.let(::jsonTags).orEmpty(),
            clickUrl = json.text("click")?.let(::httpOrNull),
            actions = json["actions"]?.let(::jsonActions).orEmpty(),
            sentAtMs = nowMs,
        )
        return BridgeMessage(key.first, key.second, payload, json["ttl"]?.let(::jsonTtl) ?: WhspProtocol.DEFAULT_TTL_SECONDS)
    }

    private fun allow(method: String, allowed: List<String>) {
        if (method !in allowed) {
            throw BridgeRefusal(
                HttpStatusCode.MethodNotAllowed.value,
                "method_not_allowed",
                "this path takes ${allowed.joinToString(" or ")}",
                allow = allowed.joinToString(", "),
            )
        }
    }

    /** The key and its topic id; a secret key, a topic name or a key that doesn't decode is `bad_key`. */
    private suspend fun publishKey(text: String): Pair<String, String> {
        if (text.startsWith(WhspProtocol.SEC_PREFIX)) {
            throw badKey("that's a secret key: the bridge needs only the topic's publish key (whsp_pub_…), and shouldn't hold the other")
        }
        if (!text.startsWith(WhspProtocol.PUB_PREFIX)) {
            throw badKey("the path is a topic's publish key (whsp_pub_…, as 'whsp topics key' prints it), not a topic name")
        }
        return try {
            text to WhspCrypto.deriveTopicIdFromPublic(text)
        } catch (_: IllegalArgumentException) {
            throw badKey("that publish key doesn't decode: copy it whole")
        }
    }

    private fun priority(text: String): Int =
        Priority.parse(text) ?: throw badRequest("the priority is 1 to 5, or min, low, default, high, max or urgent, not '$text'")

    private fun tags(text: String): List<String> = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    /** The URL when it's `http` or `https`, the only kind whsp's clients open; anything else is left out. */
    private fun httpOrNull(url: String): String? = url.trim().takeIf { it.startsWith("https://") || it.startsWith("http://") }

    /** Hours or days (`12h`, `3d`) or seconds, from an hour to the most any relay keeps; the relay refuses more than its own. */
    private fun ttl(text: String): Int {
        val trimmed = text.trim().lowercase()
        val unit = TTL_UNITS[trimmed.lastOrNull()]
        val seconds = if (unit != null) trimmed.dropLast(1).toLongOrNull()?.times(unit) else trimmed.toLongOrNull()
        if (seconds == null || seconds !in WhspProtocol.MIN_TTL_SECONDS..WhspProtocol.MAX_TTL_CEILING_SECONDS) {
            throw BridgeRefusal(
                HttpStatusCode.BadRequest.value,
                "bad_ttl",
                "the ttl is hours or days from 1h, like 12h or 3d, or seconds from 3600, not '$text'",
            )
        }
        return seconds.toInt()
    }

    /** ntfy's header form, `view, Label, https://…; http, …`, with fields that may be quoted or named; or a JSON array. */
    private fun actionsText(text: String): List<NotificationAction> {
        if (text.startsWith("[")) {
            val json = try {
                cliJson.parseToJsonElement(text)
            } catch (_: SerializationException) {
                throw badRequest("the actions aren't JSON")
            }
            return jsonActions(json)
        }
        val definitions = split(text, ';').filter { it.isNotBlank() }
        if (definitions.size > MAX_ACTIONS) throw tooManyActions()
        return definitions.mapNotNull { definition ->
            val fields = split(definition, ',').map { it.trim() }
            val named = fields.filter { NAMED_FIELD.containsMatchIn(it) }
                .associate { it.substringBefore('=').lowercase() to unquote(it.substringAfter('=')) }
            val positional = fields.filterNot { NAMED_FIELD.containsMatchIn(it) }.map(::unquote)
            action(named["action"] ?: positional.getOrNull(0), named["label"] ?: positional.getOrNull(1), named["url"] ?: positional.getOrNull(2))
        }
    }

    private fun jsonActions(json: JsonElement): List<NotificationAction> {
        if (json !is JsonArray || json.any { it !is JsonObject }) throw badRequest("the actions must be a list of objects")
        if (json.size > MAX_ACTIONS) throw tooManyActions()
        return json.mapNotNull { item ->
            val fields = item as JsonObject
            action(fields.text("action"), fields.text("label"), fields.text("url"))
        }
    }

    /** A `view` action as a button; another kind whsp can't do goes, and an unknown kind is refused. */
    private fun action(kind: String?, label: String?, url: String?): NotificationAction? {
        val type = kind?.trim()?.lowercase()
        if (type !in ACTION_KINDS) throw badRequest("an action is view, broadcast, http or copy, not '${kind.orEmpty()}'")
        if (type != "view") return null
        if (label.isNullOrBlank() || url.isNullOrBlank()) throw badRequest("a view action needs a label and a URL")
        return httpOrNull(url)?.let { NotificationAction(label.trim(), it) }
    }

    private fun jsonPriority(json: JsonElement): Int? = when {
        json is JsonNull -> null
        json is JsonPrimitive && json.isString -> priority(json.content)
        json is JsonPrimitive -> json.intOrNull?.takeIf { it in 1..5 } ?: throw badRequest("the priority is 1 to 5, not ${json.content}")
        else -> throw badRequest("the priority is 1 to 5")
    }

    private fun jsonTags(json: JsonElement): List<String> {
        if (json is JsonNull) return emptyList()
        if (json !is JsonArray || json.any { it !is JsonPrimitive || !it.isString }) throw badRequest("the tags must be a list of text")
        return json.map { (it as JsonPrimitive).content.trim() }.filter { it.isNotEmpty() }
    }

    private fun jsonTtl(json: JsonElement): Int? = when {
        json is JsonNull -> null
        json is JsonPrimitive -> ttl(json.content)
        else -> throw BridgeRefusal(HttpStatusCode.BadRequest.value, "bad_ttl", "the ttl is hours or days, like \"12h\", or seconds")
    }

    /** A field that is text, or null when it's absent or null; any other type is refused. */
    private fun JsonObject.text(name: String): String? = when (val value = this[name]) {
        null, is JsonNull -> null
        is JsonPrimitive if value.isString -> value.content
        else -> throw badRequest("\"$name\" must be text")
    }

    /** [text] split at [separator] where it isn't inside quotes; a quote opens only where a field starts. */
    private fun split(text: String, separator: Char): List<String> {
        val parts = ArrayList<String>()
        val current = StringBuilder()
        var quote: Char? = null
        for (c in text) {
            when {
                quote != null -> {
                    if (c == quote) quote = null
                    current.append(c)
                }
                (c == '"' || c == '\'') && current.isBlank() -> {
                    quote = c
                    current.append(c)
                }
                c == separator -> {
                    parts += current.toString()
                    current.clear()
                }
                else -> current.append(c)
            }
        }
        parts += current.toString()
        return parts
    }

    private fun unquote(field: String): String {
        val trimmed = field.trim()
        val quoted = trimmed.length >= 2 && trimmed.first() in "\"'" && trimmed.last() == trimmed.first()
        return if (quoted) trimmed.substring(1, trimmed.length - 1) else trimmed
    }

    private fun badRequest(message: String) = BridgeRefusal(HttpStatusCode.BadRequest.value, "bad_request", message)

    private fun badKey(message: String) = BridgeRefusal(HttpStatusCode.BadRequest.value, "bad_key", message)

    private fun tooManyActions() = badRequest("at most $MAX_ACTIONS actions")

    /** An option by any of its names, as a header in any case or a query parameter; blank, or a value [accept] turns down, is absent. */
    private class Params(private val header: (String) -> String?, private val query: Parameters) {
        operator fun get(names: List<String>): String? = get(names) { true }

        fun get(names: List<String>, accept: (String) -> Boolean): String? = names.asSequence()
            .flatMap { name -> sequenceOf(header(name), query.names().firstOrNull { it.equals(name, ignoreCase = true) }?.let { query[it] }) }
            .mapNotNull { it?.trim()?.takeIf { value -> value.isNotEmpty() && accept(value) } }
            .firstOrNull()
    }
}
