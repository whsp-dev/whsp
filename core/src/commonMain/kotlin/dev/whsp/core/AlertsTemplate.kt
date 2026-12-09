package dev.whsp.core

import dev.whsp.core.TemplatePriority.DEFAULT
import dev.whsp.core.TemplatePriority.HIGH
import dev.whsp.core.TemplatePriority.LOW
import dev.whsp.core.TemplatePriority.URGENT
import kotlinx.serialization.json.JsonObject

/**
 * Grafana's alerting and Alertmanager: one group of alerts, Grafana's a superset of Alertmanager's, titled the way both title
 * theirs (`[FIRING:2]`). Grafana before 11 sent a flat alert of its own (`ruleName`, `ruleUrl`, `state`), read too.
 */
internal object AlertsTemplate {
    fun read(obj: JsonObject): NotificationPayload? {
        val alerts = obj.arr("alerts")?.filterIsInstance<JsonObject>() ?: return legacy(obj)
        val status = obj.str("status") ?: alerts.firstNotNullOfOrNull { it.str("status") } ?: "firing"
        // One name for the group: the alerts' own when they share it, else the receiver's.
        val names = alerts.mapNotNull { it.str("labels", "alertname") }.distinct()
        val name = obj.str("commonLabels", "alertname") ?: names.singleOrNull() ?: obj.str("receiver")
        val count = alerts.count { (it.str("status") ?: status) == status } + (obj.int("truncatedAlerts") ?: 0)
        val severity = (obj.str("commonLabels", "severity") ?: alerts.firstNotNullOfOrNull { it.str("labels", "severity") })?.lowercase()
        val first = alerts.firstOrNull()
        return NotificationPayload(
            title = listOfNotNull("[${status.uppercase()}:$count]", name).joinToString(" "),
            body = body(alerts, status, named = names.size > 1),
            priority = priority(status, severity),
            tags = listOfNotNull(severity),
            clickUrl = first?.url("panelURL") ?: first?.url("dashboardURL") ?: first?.url("generatorURL") ?: obj.url("externalURL"),
            // A runbook and a silence are one alert's: offered only when the message is about one.
            actions = alerts.singleOrNull()?.let(::actions).orEmpty(),
        )
    }

    private fun body(alerts: List<JsonObject>, status: String, named: Boolean): String {
        val texts = alerts.map { alert ->
            val text = alert.str("annotations", "summary") ?: alert.str("annotations", "description") ?: alert.str("labels", "alertname").orEmpty()
            val withName = alert.str("labels", "alertname")?.takeIf { named && it != text }?.let { "$it: $text" } ?: text
            alert.str("status")?.takeIf { it != status }?.let { "[${it.uppercase()}] $withName" } ?: withName
        }
        val alert = alerts.singleOrNull() ?: return listed(texts)
        return lines(texts.single(), alert.str("annotations", "description")?.takeIf { it != texts.single() })
    }

    private fun priority(status: String, severity: String?): Int = when {
        status == "resolved" -> LOW
        severity == "critical" || severity == "page" -> URGENT
        severity == "info" || severity == "none" -> DEFAULT
        else -> HIGH
    }

    private fun actions(alert: JsonObject): List<NotificationAction> = listOfNotNull(
        alert.url("annotations", "runbook_url")?.let { NotificationAction("Runbook", it) },
        alert.url("silenceURL")?.let { NotificationAction("Silence", it) },
    )

    private fun legacy(obj: JsonObject): NotificationPayload? {
        val rule = obj.str("ruleName") ?: return null
        return NotificationPayload(
            title = obj.str("title") ?: rule,
            body = obj.str("message") ?: rule,
            priority = when (obj.str("state")) {
                "alerting" -> HIGH
                "ok", "paused" -> LOW
                else -> DEFAULT
            },
            clickUrl = obj.url("ruleUrl"),
        )
    }
}
