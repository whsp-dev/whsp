package dev.whsp.core

import dev.whsp.core.TemplatePriority.DEFAULT
import dev.whsp.core.TemplatePriority.HIGH
import dev.whsp.core.TemplatePriority.LOW
import dev.whsp.core.TemplatePriority.URGENT
import kotlinx.serialization.json.JsonObject

/**
 * The Webhook connection of Sonarr, Radarr, Lidarr, Readarr and Prowlarr: an `eventType`, the instance's name, and the media it's
 * about (a series, movie, artist or author) when there is some.
 */
internal object ServarrTemplate {
    fun read(obj: JsonObject): NotificationPayload? {
        val event = obj.str("eventType") ?: return null
        val episode = obj.arr("episodes")?.firstOrNull() as? JsonObject
        return NotificationPayload(
            title = "${obj.str("instanceName") ?: "Servarr"} · ${title(obj, event)}",
            body = lines(media(obj, episode), episode?.str("title"), detail(obj, event)),
            priority = priority(event, obj.str("level")),
            clickUrl = obj.url("wikiUrl") ?: obj.url("applicationUrl"),
        )
    }

    /** The event in the app's own words: its eventType, with a health check's level or an upgrade's mark. */
    private fun title(obj: JsonObject, event: String): String = when {
        event == "Health" -> listOfNotNull(event, obj.str("level")).joinToString(" · ")
        event == "Download" && obj.bool("isUpgrade") == true -> "$event · upgrade"
        else -> event
    }

    private fun media(obj: JsonObject, episode: JsonObject?): String? = listOfNotNull(
        obj.str("series", "title") ?: obj.str("movie", "title") ?: obj.str("artist", "name") ?: obj.str("author", "name"),
        obj.int("movie", "year")?.let { "($it)" },
        episode?.let { e -> e.int("seasonNumber")?.let { s -> e.int("episodeNumber")?.let { n -> "S${pad(s)}E${pad(n)}" } } },
        obj.str("album", "title") ?: obj.str("book", "title"),
    ).joinToString(" ").takeIf { it.isNotEmpty() }

    private fun detail(obj: JsonObject, event: String): String? = when (event) {
        "Health", "HealthRestored" -> obj.str("message")
        "ApplicationUpdate" -> obj.str("previousVersion")?.let { from -> obj.str("newVersion")?.let { "$from → $it" } } ?: obj.str("message")
        "ManualInteractionRequired" -> obj.str("downloadInfo", "title")
        else -> {
            val quality = obj.str("release", "quality") ?: obj.str("episodeFile", "quality") ?: obj.str("movieFile", "quality")
            listOfNotNull(quality, obj.str("release", "indexer")).joinToString(" · ").takeIf { it.isNotEmpty() }
                ?: obj.str("release", "releaseTitle")
        }
    }

    private fun priority(event: String, level: String?): Int = when (event) {
        "Health" -> when (level) {
            "error" -> URGENT
            "warning" -> HIGH
            else -> DEFAULT
        }
        "ManualInteractionRequired", "DownloadFailure", "ImportFailure" -> HIGH
        "HealthRestored", "Rename", "Retag", "Test" -> LOW
        else -> DEFAULT
    }

    private fun pad(number: Int): String = number.toString().padStart(2, '0')
}
