package dev.whsp.cli

import dev.whsp.core.NotificationAction
import dev.whsp.core.NotificationPayload
import dev.whsp.core.RelayMessage
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A message as `whsp sub` prints it: the relay's envelope fields beside the payload it opened. `--json` prints one per line. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class OpenedMessage(
    val id: String,
    @SerialName("topic_id") val topicId: String,
    /** The vault topic's name, when it was read by name; left out of the JSON for a raw key. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val topic: String? = null,
    @SerialName("created_at_ms") val createdAtMs: Long,
    /** When the relay removes it, by the server's clock; left out for a server too old to say. */
    @SerialName("expires_at_ms") @EncodeDefault(EncodeDefault.Mode.NEVER) val expiresAtMs: Long? = null,
    val title: String?,
    val body: String,
    val priority: Int,
    val tags: List<String>,
    @SerialName("click_url") val clickUrl: String?,
    val actions: List<NotificationAction>,
    @SerialName("sent_at_ms") val sentAtMs: Long?,
) {
    fun toJsonLine(): String = cliJson.encodeToString(this)

    /**
     * Readable lines: the time, the priority when it isn't the default, the title, the body's first line and the tags; then the rest
     * of the body, the click URL, the actions and when it expires, indented. Control characters are replaced, so a publisher can't send escape
     * sequences to the subscriber's terminal. [labelled] puts the topic's name after the time, for a run that follows several.
     */
    fun toPlainLines(labelled: Boolean = false, formatTime: (Long) -> String): List<String> {
        val bodyLines = body.lines().map(::printable)
        val header = buildString {
            append(formatTime(createdAtMs))
            append("  ")
            if (labelled && topic != null) append(printable(topic)).append(" | ")
            Priority.nameOf(priority).takeIf { priority != Priority.DEFAULT }?.let { append("[$it] ") }
            title?.takeIf { it.isNotBlank() }?.let { append(printable(it)).append(": ") }
            append(bodyLines.first())
            tags.forEach { append(" #").append(printable(it)) }
        }
        return buildList {
            add(header)
            bodyLines.drop(1).forEach { add("  $it") }
            clickUrl?.let { add("  link: ${printable(it)}") }
            actions.forEach { add("  [${printable(it.label)}] ${printable(it.url)}") }
            expiresAtMs?.let { add("  expires: ${formatTime(it)}") }
        }
    }

    companion object {
        fun of(message: RelayMessage, payload: NotificationPayload, topic: String? = null) = OpenedMessage(
            id = message.id,
            topicId = message.topicId,
            topic = topic,
            createdAtMs = message.createdAtMs,
            expiresAtMs = message.expiresAtMs,
            title = payload.title,
            body = payload.body,
            priority = payload.priority,
            tags = payload.tags,
            clickUrl = payload.clickUrl,
            actions = payload.actions,
            sentAtMs = payload.sentAtMs,
        )
    }
}

/** Notification priorities, `1` (min) to `5` (max), by number or by name. */
object Priority {
    const val DEFAULT = 3
    private val names = listOf("min", "low", "default", "high", "max")

    fun nameOf(priority: Int): String = names.getOrNull(priority - 1) ?: priority.toString()

    /** `1` to `5`, or `min`, `low`, `default`, `high`, `max` (`urgent` is `max`); null for anything else. */
    fun parse(text: String): Int? {
        val name = text.trim().lowercase()
        name.toIntOrNull()?.let { return it.takeIf { n -> n in 1..names.size } }
        if (name == "urgent") return names.size
        return names.indexOf(name).takeIf { it >= 0 }?.plus(1)
    }
}
