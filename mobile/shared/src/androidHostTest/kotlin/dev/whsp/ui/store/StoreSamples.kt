package dev.whsp.ui.store

import dev.whsp.core.NotificationAction
import dev.whsp.core.NotificationPayload
import dev.whsp.core.RelayMessage
import dev.whsp.data.OpenedMessage
import dev.whsp.ui.components.feedback.LiveState
import dev.whsp.ui.inbox.InboxFilter
import dev.whsp.ui.inbox.InboxRow
import dev.whsp.ui.inbox.InboxTopic
import dev.whsp.ui.inbox.InboxUiState
import dev.whsp.ui.inbox.SearchProgress
import dev.whsp.ui.inbox.SearchState
import dev.whsp.ui.message.MessageUiState
import dev.whsp.ui.screens.NOW
import dev.whsp.ui.topic.TopicUiState
import dev.whsp.ui.topics.TopicItem
import dev.whsp.ui.topics.TopicsUiState
import org.json.JSONObject

// The store's sample account: a person with a few machines and a home, a day and a half of messages. Names and addresses are
// stand-ins: example.com, the 203.0.113.0/24 documentation range, and hosts under .internal, the suffix kept for private networks
// (self-hosted tools like Jenkins and Grafana, which have no push of their own to a phone). What the account's own words say is
// in mobile/store/locales/<code>.json, so each language's screenshots read as that language's.
private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE
private const val DAY = 24 * HOUR

private val topicKeys = listOf("ci", "home", "backups", "server", "nas", "certs", "reports")

// The days since each topic was added, in that order.
private val added = listOf(8L, 12L, 24L, 31L, 33L, 47L, 60L)

/** The sample account's screens in the words of [words], a locale file's `samples`. */
internal class StoreSamples(private val words: JSONObject) {
    private fun word(group: String, key: String): String = words.getJSONObject(group).getString(key)

    private val topics = topicKeys.mapIndexed { i, key -> InboxTopic("t$i", word("topics", key)) }
    private val ids = topicKeys.zip(topics).toMap()
    private val names = topics.associate { it.id to it.name }

    private fun message(seq: Long, topic: String, ago: Long, payload: NotificationPayload, read: Boolean = true): OpenedMessage {
        val id = ids.getValue(topic).id
        return OpenedMessage(RelayMessage("m$seq", id, 1, "sealed", NOW - ago, payload.priority, seq), payload, read)
    }

    private fun payload(group: String) = NotificationPayload(word(group, "title"), word(group, "body"))

    private val deploy =
        message(
            7,
            "ci",
            20 * MINUTE,
            NotificationPayload(
                title = word("deploy", "title"),
                body = word("deploy", "body"),
                priority = 4,
                tags = listOf("deploy", "ci"),
                clickUrl = "https://jenkins.internal/job/api/812/",
                actions = listOf(NotificationAction(word("deploy", "action"), "https://jenkins.internal/job/api/812/")),
            ),
            read = false,
        )
    private val washing = message(6, "home", HOUR + 8 * MINUTE, payload("washing"), read = false)
    private val backup = message(5, "backups", 2 * HOUR + 20 * MINUTE, payload("backup"))
    private val rootLogin = message(4, "server", 3 * HOUR + 45 * MINUTE, payload("rootLogin").copy(priority = 4))
    private val disk =
        message(
            3,
            "nas",
            13 * HOUR,
            NotificationPayload(
                body = word("disk", "body"),
                priority = 5,
                tags = listOf("disk", "nas-01"),
                clickUrl = "https://grafana.internal/d/nas-01/disks",
                actions = listOf(NotificationAction(word("disk", "action"), "https://grafana.internal/d/nas-01/disks")),
            ),
        )
    private val certificate = message(2, "certs", 17 * HOUR + 30 * MINUTE, payload("certificate").copy(priority = 2))
    private val laptopBackup = message(8, "backups", 33 * HOUR + 50 * MINUTE, payload("laptopBackup"))
    private val digest = message(1, "reports", 74 * HOUR, NotificationPayload(body = word("digest", "body"), priority = 1))

    private val everything = listOf(deploy, washing, backup, rootLogin, disk, certificate, laptopBackup, digest)

    private fun rows(messages: List<OpenedMessage>) = messages.map { InboxRow.Opened(it, names.getValue(it.topicId)) }

    val inbox =
        InboxUiState(topics = topics, rows = rows(everything), count = everything.size, loaded = true, live = LiveState.Live)

    val search =
        InboxUiState(
            topics = topics,
            query = words.getString("searchQuery"),
            rows = rows(listOf(backup, laptopBackup)),
            count = 2,
            loaded = true,
            live = LiveState.Live,
            search = SearchProgress(SearchState.Done, everything.size, digest.relay.createdAtMs),
        )

    private val urgent = listOf(deploy, rootLogin, disk)
    val highAndUp =
        InboxUiState(
            topics = topics,
            filter = InboxFilter(highOnly = true),
            rows = rows(urgent),
            count = urgent.size,
            loaded = true,
            live = LiveState.Live,
        )

    val message = MessageUiState(message = deploy.copy(read = true), topicName = ids.getValue("ci").name)
    val urgentMessage = MessageUiState(message = disk, topicName = ids.getValue("nas").name)
    val backupMessage = MessageUiState(message = backup, topicName = ids.getValue("backups").name)

    // The same account's topics, as Topics lists them, one muted.
    val topicList =
        TopicsUiState(
            topics = topics.mapIndexed { i, topic ->
                TopicItem(topic.id, topic.name, NOW - added[i] * DAY, muted = topic.id == ids.getValue("reports").id)
            },
        )

    private val backups = topicList.topics.first { it.id == ids.getValue("backups").id }
    val backupsId = backups.id

    /** The backups topic: a made-up publish key, the shape of a real one. */
    val topic =
        TopicUiState(
            backups.name,
            backups.addedAtMs,
            "BMkRm-ZG9bz-JzCfk-R1W21Ir4GQuXUkYGa7vlk8fyNZR2aL2Ca8RNYzpoxcaVRPaSoL0VmsT1iTgYVABmAerIM",
        )

    val sendTitle = word("sendTest", "title")
    val sendBody = word("sendTest", "body")
}

/** [state] with [message] open beside it on a tablet: its row selected and, opened, read. */
internal fun reading(state: InboxUiState, message: MessageUiState): Pair<InboxUiState, String?> {
    val id = message.message?.id
    val rows = state.rows.map { row -> if (row is InboxRow.Opened && row.message.id == id) row.copy(message = row.message.copy(read = true)) else row }
    return state.copy(rows = rows) to id
}
