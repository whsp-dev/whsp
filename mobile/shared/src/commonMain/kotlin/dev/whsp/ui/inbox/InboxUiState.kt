package dev.whsp.ui.inbox

import androidx.compose.runtime.Immutable
import dev.whsp.data.CacheFilter
import dev.whsp.data.OpenedMessage
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.components.feedback.LiveState

/** A topic the inbox can filter by: one of the vault's, [muted] ones left out of the list until picked. */
@Immutable
data class InboxTopic(val id: String, val name: String, val muted: Boolean = false)

/**
 * What the list shows. [topic] and [highOnly] are the server's filters (it sees both), so a filtered list pages the same way;
 * [unreadOnly] is this phone's, as only it knows what's been read.
 */
@Immutable
data class InboxFilter(val topic: String? = null, val highOnly: Boolean = false, val unreadOnly: Boolean = false) {
    val cache: CacheFilter get() = CacheFilter(topic, if (highOnly) HIGH else 1)

    private companion object {
        /** "High and up": high and max, the priorities that ring through. */
        const val HIGH = 4
    }
}

/** One message in the list: opened, or a far-off one whose plaintext was let go until the reader scrolls near it again. */
@Immutable
sealed interface InboxRow {
    val id: String
    val createdAtMs: Long

    data class Opened(val message: OpenedMessage, val topicName: String) : InboxRow {
        override val id: String get() = message.id
        override val createdAtMs: Long get() = message.relay.createdAtMs
    }

    data class Sealed(override val id: String, override val createdAtMs: Long) : InboxRow
}

/** [Paused]: it has found as many as it holds open at once, and waits to be asked for more. */
enum class SearchState { Running, Done, Stopped, Paused }

/** How far a search has looked: [searched] messages, back to [oldestMs]. */
@Immutable
data class SearchProgress(val state: SearchState, val searched: Int, val oldestMs: Long?)

/** The account already has as many devices getting notifications as the server allows, [max] (null when it didn't say). */
@Immutable
data class DevicesFull(val max: Int?)

/** Why the list is empty, which says what it teaches. */
enum class InboxEmpty { NoTopics, AllMuted, NoMessages, NothingUnread, NoMatches }

@Immutable
data class InboxUiState(
    val topics: List<InboxTopic> = emptyList(),
    val filter: InboxFilter = InboxFilter(),
    val query: String = "",
    val rows: List<InboxRow> = emptyList(),
    /** Which list [rows] is: a new number each time a filter's rows replace another's, which the screen shows without moving rows. */
    val list: Int = 0,
    val count: Int = 0,
    val more: Boolean = false,
    /** Whether the list for the filter has been loaded (or failed to), so it has an end to show. */
    val loaded: Boolean = false,
    /** Whether the list has taken a while to open: the rows on screen are the previous filter's, or there are none yet. */
    val opening: Boolean = false,
    val loadingOlder: Boolean = false,
    val olderError: UiMessage? = null,
    val deleteError: UiMessage? = null,
    /** Whether the picked muted topic is being unmuted, and why it couldn't be. */
    val unmuting: Boolean = false,
    val unmuteError: UiMessage? = null,
    /** The server refused to wake this device because every place is taken (`device_limit`): the card that says so. */
    val devicesFull: DevicesFull? = null,
    /** The names of the vault's topics the server no longer carries, in the vault's order: the alert that says so. */
    val goneTopics: List<String> = emptyList(),
    val live: LiveState = LiveState.Waiting,
    val search: SearchProgress? = null,
    val empty: InboxEmpty? = null,
) {
    val searching: Boolean get() = search != null

    /** Whether there may be more than [count]: the list isn't all loaded, or the search hasn't looked through all of it. */
    val countMore: Boolean get() = search?.let { it.state != SearchState.Done } ?: more

    /** The name of the topic filtered by, if one is. */
    val topicName: String? get() = filter.topic?.let { id -> topics.firstOrNull { it.id == id }?.name }

    /** Whether the topic filtered by is muted: its messages show under a note that says so, with a way to unmute it. */
    val topicMuted: Boolean get() = filter.topic?.let { id -> topics.firstOrNull { it.id == id }?.muted } == true
}
