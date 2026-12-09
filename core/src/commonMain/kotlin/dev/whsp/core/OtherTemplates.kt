package dev.whsp.core

import dev.whsp.core.TemplatePriority.DEFAULT
import dev.whsp.core.TemplatePriority.HIGH
import dev.whsp.core.TemplatePriority.LOW
import dev.whsp.core.TemplatePriority.URGENT
import kotlinx.serialization.json.JsonObject

/** The templates of services with one kind of message, or two: Diun and Netdata Cloud. */
internal object OtherTemplates {
    /** Diun: one image, new or updated, in Diun's own words (its default templates'), then where it runs. */
    fun diun(obj: JsonObject): NotificationPayload? {
        val image = obj.str("image") ?: return null
        val status = obj.str("status")
        val where = listOfNotNull(obj.str("hostname"), obj.str("provider"), obj.str("platform")).joinToString(" · ").takeIf { it.isNotEmpty() }
        return NotificationPayload(
            title = when (status) {
                "new" -> "$image is available"
                "update" -> "$image has been updated"
                else -> listOfNotNull(image, status).joinToString(" ")
            },
            body = lines(where, obj.str("metadata", "ctn_names")),
            priority = when (status) {
                "unchange", "skip" -> LOW
                "error" -> HIGH
                else -> DEFAULT
            },
            clickUrl = obj.url("hub_link"),
        )
    }

    /**
     * Netdata Cloud: an alert, or a node that became reachable or unreachable. Its test carries a token to paste back into Netdata,
     * so it comes as it was sent (no message here).
     */
    fun netdata(obj: JsonObject): NotificationPayload? {
        val severity = obj.str("severity")?.lowercase()
        val priority = when (severity) {
            "critical" -> URGENT
            "warning" -> HIGH
            "clear", "info" -> LOW
            else -> DEFAULT
        }
        val alert = obj.str("alert")
        if (alert != null) {
            return NotificationPayload(
                title = listOfNotNull(severity?.let { "[${it.uppercase()}]" }, alert).joinToString(" "),
                body = lines(obj.str("message"), obj.str("info"), listOfNotNull(obj.str("chart"), obj.str("duration")).joinToString(" · ")),
                priority = priority,
                tags = listOfNotNull(severity),
                clickUrl = obj.url("alert_url") ?: obj.url("alarm_url"),
            )
        }
        val host = obj.str("host") ?: return null
        val status = obj.obj("status") ?: return null
        return NotificationPayload(
            title = listOfNotNull(host, status.str("text")).joinToString(" "),
            body = obj.str("message").orEmpty(),
            priority = priority,
            clickUrl = obj.url("url"),
        )
    }
}
