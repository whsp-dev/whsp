package dev.whsp.ui.store

import dev.whsp.core.NotificationAction
import dev.whsp.core.NotificationPayload
import dev.whsp.core.RelayMessage
import dev.whsp.data.OpenedMessage
import dev.whsp.ui.components.feedback.LiveState
import dev.whsp.ui.inbox.InboxEmpty
import dev.whsp.ui.inbox.InboxFilter
import dev.whsp.ui.inbox.InboxRow
import dev.whsp.ui.inbox.InboxTopic
import dev.whsp.ui.inbox.InboxUiState
import dev.whsp.ui.inbox.SearchProgress
import dev.whsp.ui.inbox.SearchState
import dev.whsp.ui.message.MessageUiState
import dev.whsp.ui.screens.NOW

// The store's sample account: a person with a few machines and a home, a day and a half of messages. Names and addresses are
// stand-ins: example.com, the 203.0.113.0/24 documentation range, and hosts under .internal, the suffix kept for private networks
// (self-hosted tools like Jenkins and Grafana, which have no push of their own to a phone).
private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE

private val topics =
    listOf("ci", "home", "backups", "server", "nas", "certs", "reports").mapIndexed { i, name -> InboxTopic("t$i", name) }
private val names = topics.associate { it.id to it.name }

private fun message(seq: Long, topic: String, ago: Long, payload: NotificationPayload, read: Boolean = true): OpenedMessage {
    val id = topics.first { it.name == topic }.id
    return OpenedMessage(RelayMessage("m$seq", id, 1, "sealed", NOW - ago, payload.priority, seq), payload, read)
}

private val deploy =
    message(
        7,
        "ci",
        20 * MINUTE,
        NotificationPayload(
            title = "Deploy failed",
            body = "main: 3 tests failed in auth/session. The previous release is still serving.",
            priority = 4,
            tags = listOf("deploy", "ci"),
            clickUrl = "https://jenkins.internal/job/api/812/",
            actions = listOf(NotificationAction("Open build", "https://jenkins.internal/job/api/812/")),
        ),
        read = false,
    )
private val washing =
    message(6, "home", HOUR + 8 * MINUTE, NotificationPayload("Washing done", "Cycle finished at 10:52. The door is unlocked."), read = false)
private val backup =
    message(5, "backups", 2 * HOUR + 20 * MINUTE, NotificationPayload("Backup finished", "nas-01: 412 GB in 38 min.\nNext run at 02:00."))
private val rootLogin =
    message(
        4,
        "server",
        3 * HOUR + 45 * MINUTE,
        NotificationPayload("Root login on web-01", "From 203.0.113.24 by key. Not you? Lock the account.", priority = 4),
    )
private val disk =
    message(
        3,
        "nas",
        13 * HOUR,
        NotificationPayload(
            body = "Disk /dev/sda1 is 97% full",
            priority = 5,
            tags = listOf("disk", "nas-01"),
            clickUrl = "https://grafana.internal/d/nas-01/disks",
            actions = listOf(NotificationAction("Open dashboard", "https://grafana.internal/d/nas-01/disks")),
        ),
    )
private val certificate =
    message(
        2,
        "certs",
        17 * HOUR + 30 * MINUTE,
        NotificationPayload("Certificate renews soon", "example.com renews on Dec 12. Nothing to do.", priority = 2),
    )
private val laptopBackup =
    message(8, "backups", 33 * HOUR + 50 * MINUTE, NotificationPayload("Backup finished", "laptop: 38 GB in 6 min. Next run at 02:00."))
private val digest = message(1, "reports", 74 * HOUR, NotificationPayload(body = "Weekly digest is ready", priority = 1))

private val everything = listOf(deploy, washing, backup, rootLogin, disk, certificate, laptopBackup, digest)

private fun rows(messages: List<OpenedMessage>) = messages.map { InboxRow.Opened(it, names.getValue(it.topicId)) }

internal val storeInbox =
    InboxUiState(topics = topics, rows = rows(everything), count = everything.size, loaded = true, live = LiveState.Live)

internal val storeSearch =
    InboxUiState(
        topics = topics,
        query = "backup",
        rows = rows(listOf(backup, laptopBackup)),
        count = 2,
        loaded = true,
        live = LiveState.Live,
        search = SearchProgress(SearchState.Done, everything.size, digest.relay.createdAtMs),
    )

private val urgent = listOf(deploy, rootLogin, disk)
internal val storeHighAndUp =
    InboxUiState(
        topics = topics,
        filter = InboxFilter(highOnly = true),
        rows = rows(urgent),
        count = urgent.size,
        loaded = true,
        live = LiveState.Live,
    )

internal val storeEmpty =
    InboxUiState(topics = topics, loaded = true, live = LiveState.Live, empty = InboxEmpty.NoMessages, exampleTopic = "backups")

internal val storeMessage = MessageUiState(message = deploy.copy(read = true), topicName = "ci")
internal val storeUrgentMessage = MessageUiState(message = disk, topicName = "nas")
internal val storeBackupMessage = MessageUiState(message = backup, topicName = "backups")

/** [state] with [message] open beside it on a tablet: its row selected and, opened, read. */
internal fun reading(state: InboxUiState, message: MessageUiState): Pair<InboxUiState, String?> {
    val id = message.message?.id
    val rows = state.rows.map { row -> if (row is InboxRow.Opened && row.message.id == id) row.copy(message = row.message.copy(read = true)) else row }
    return state.copy(rows = rows) to id
}
