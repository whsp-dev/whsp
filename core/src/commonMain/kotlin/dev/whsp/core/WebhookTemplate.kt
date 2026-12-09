package dev.whsp.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/**
 * A service that posts its own fixed JSON, named on a webhook URL as `?template=<id>` (docs/PROTOCOL.md §3, Templates): the
 * template reads that JSON into a message, where the documented shape would refuse it for having no `title` or `body`. A
 * template never refuses a JSON object: one it doesn't recognise (a service's test, a new event) becomes a message holding the
 * JSON as it came, so nothing a service sends is lost.
 */
enum class WebhookTemplate(val id: String, internal val service: String) {
    GITHUB("github", "GitHub"),
    GRAFANA("grafana", "Grafana"),
    ALERTMANAGER("alertmanager", "Alertmanager"),
    SERVARR("servarr", "Servarr"),
    DIUN("diun", "Diun"),
    NETDATA("netdata", "Netdata"),
    ;

    /** What this template makes of [obj] (the body, [text] as it came), the service's words cut to a title's and a body's size. */
    internal fun read(obj: JsonObject, text: String, header: (String) -> String?): NotificationPayload {
        val message = when (this) {
            GITHUB -> GithubTemplate.read(obj, header)
            GRAFANA, ALERTMANAGER -> AlertsTemplate.read(obj)
            SERVARR -> ServarrTemplate.read(obj)
            DIUN -> OtherTemplates.diun(obj)
            NETDATA -> OtherTemplates.netdata(obj)
        } ?: NotificationPayload(title = service, body = text.trim())
        return message.copy(title = message.title?.let { cut(it, MAX_TITLE) }, body = cut(message.body, MAX_BODY))
    }

    companion object {
        private const val MAX_TITLE = 200
        private const val MAX_BODY = 4000

        /** The template a URL's `template` names, case ignored; null when there's none by that name. */
        fun named(name: String): WebhookTemplate? = entries.firstOrNull { it.id == name.trim().lowercase() }

        private fun cut(text: String, max: Int): String = if (text.length <= max) text else text.take(max - 1).trimEnd() + "…"
    }
}

/** The priorities a template gives, by name. */
internal object TemplatePriority {
    const val LOW = 2
    const val DEFAULT = 3
    const val HIGH = 4
    const val URGENT = 5
}

// Reading a service's JSON leniently: a field missing, null or of another type is absent, never a refusal.

private fun JsonObject.at(path: Array<out String>): Any? {
    var node: Any? = this
    for (name in path) node = (node as? JsonObject)?.get(name)
    return node
}

internal fun JsonObject.str(vararg path: String): String? = (at(path) as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }

internal fun JsonObject.int(vararg path: String): Int? = (at(path) as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull

internal fun JsonObject.bool(vararg path: String): Boolean? = (at(path) as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

internal fun JsonObject.obj(vararg path: String): JsonObject? = at(path) as? JsonObject

internal fun JsonObject.arr(vararg path: String): JsonArray? = at(path) as? JsonArray

internal fun JsonObject.url(vararg path: String): String? = str(*path)?.takeIf(WebhookPayload::isHttpUrl)

/** The parts that are there, a line each. */
internal fun lines(vararg parts: String?): String = parts.filterNot { it.isNullOrBlank() }.joinToString("\n")

/** At most [MAX_LISTED] of [items] as a list, and `+n` for the n more there were: a number, with no words to translate. */
internal fun listed(items: List<String>, total: Int = items.size): String =
    (items.take(MAX_LISTED).map { "• $it" } + listOfNotNull((total - MAX_LISTED).takeIf { it > 0 }?.let { "+$it" }))
        .joinToString("\n")

internal const val MAX_LISTED = 10
