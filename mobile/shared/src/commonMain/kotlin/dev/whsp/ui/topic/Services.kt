package dev.whsp.ui.topic

import androidx.compose.runtime.Immutable
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.topic_service_alertmanager_about
import dev.whsp.ui.resources.topic_service_alertmanager_step_1
import dev.whsp.ui.resources.topic_service_alertmanager_step_2
import dev.whsp.ui.resources.topic_service_alertmanager_step_3
import dev.whsp.ui.resources.topic_service_diun_about
import dev.whsp.ui.resources.topic_service_diun_step_1
import dev.whsp.ui.resources.topic_service_diun_step_2
import dev.whsp.ui.resources.topic_service_diun_step_3
import dev.whsp.ui.resources.topic_service_github_about
import dev.whsp.ui.resources.topic_service_github_step_1
import dev.whsp.ui.resources.topic_service_github_step_2
import dev.whsp.ui.resources.topic_service_github_step_3
import dev.whsp.ui.resources.topic_service_grafana_about
import dev.whsp.ui.resources.topic_service_grafana_step_1
import dev.whsp.ui.resources.topic_service_grafana_step_2
import dev.whsp.ui.resources.topic_service_grafana_step_3
import dev.whsp.ui.resources.topic_service_netdata_about
import dev.whsp.ui.resources.topic_service_netdata_step_1
import dev.whsp.ui.resources.topic_service_netdata_step_2
import dev.whsp.ui.resources.topic_service_netdata_step_3
import dev.whsp.ui.resources.topic_service_servarr_about
import dev.whsp.ui.resources.topic_service_servarr_step_1
import dev.whsp.ui.resources.topic_service_servarr_step_2
import dev.whsp.ui.resources.topic_service_servarr_step_3
import org.jetbrains.compose.resources.StringResource

/**
 * A step of a service's setup: a sentence, naming [ui] (something on the service's own screens or in its settings, shown as the
 * service has it) where it has one.
 */
@Immutable
data class ServiceStep(val text: StringResource, val ui: String? = null)

/**
 * A service a webhook topic can take as it sends (the web's `services.ts`, design/webhook-templates.html): its own JSON, which the
 * server reads when the URL names its [template] (docs/PROTOCOL.md §3, Templates). The [name] is the service's own.
 */
@Immutable
data class Service(val template: String, val name: String, val about: StringResource, val steps: List<ServiceStep>) {
    /** The webhook URL [url], naming this service's template. */
    fun url(url: String): String = "$url$suffix"

    /** What [url] adds to the webhook URL. */
    val suffix: String get() = "?template=$template"
}

val SERVICES: List<Service> = listOf(
    Service(
        "github",
        "GitHub",
        Res.string.topic_service_github_about,
        listOf(
            ServiceStep(Res.string.topic_service_github_step_1, "Settings → Webhooks → Add webhook"),
            ServiceStep(Res.string.topic_service_github_step_2, "Payload URL"),
            ServiceStep(Res.string.topic_service_github_step_3, "Add webhook"),
        ),
    ),
    Service(
        "grafana",
        "Grafana",
        Res.string.topic_service_grafana_about,
        listOf(
            ServiceStep(Res.string.topic_service_grafana_step_1, "Alerting → Contact points → Add contact point"),
            ServiceStep(Res.string.topic_service_grafana_step_2, "Webhook"),
            ServiceStep(Res.string.topic_service_grafana_step_3),
        ),
    ),
    Service(
        "alertmanager",
        "Alertmanager",
        Res.string.topic_service_alertmanager_about,
        listOf(
            ServiceStep(Res.string.topic_service_alertmanager_step_1, "webhook_configs"),
            ServiceStep(Res.string.topic_service_alertmanager_step_2, "url"),
            ServiceStep(Res.string.topic_service_alertmanager_step_3),
        ),
    ),
    Service(
        "servarr",
        "Sonarr / Radarr",
        Res.string.topic_service_servarr_about,
        listOf(
            ServiceStep(Res.string.topic_service_servarr_step_1, "Settings → Connect → + → Webhook"),
            ServiceStep(Res.string.topic_service_servarr_step_2, "POST"),
            ServiceStep(Res.string.topic_service_servarr_step_3),
        ),
    ),
    Service(
        "diun",
        "Diun",
        Res.string.topic_service_diun_about,
        listOf(
            ServiceStep(Res.string.topic_service_diun_step_1, "notif"),
            ServiceStep(Res.string.topic_service_diun_step_2, "endpoint"),
            ServiceStep(Res.string.topic_service_diun_step_3),
        ),
    ),
    Service(
        "netdata",
        "Netdata",
        Res.string.topic_service_netdata_about,
        listOf(
            ServiceStep(Res.string.topic_service_netdata_step_1, "Alerts & Notifications → Notification Methods"),
            ServiceStep(Res.string.topic_service_netdata_step_2, "Webhook"),
            ServiceStep(Res.string.topic_service_netdata_step_3),
        ),
    ),
)
