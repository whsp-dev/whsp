package dev.whsp.ui.inbox

import androidx.compose.runtime.Immutable
import dev.whsp.data.CacheFilter
import dev.whsp.data.OpenedMessage
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.components.feedback.LiveState

/** A topic the inbox can filter by: an unmuted one of the vault's. */
@Immutable
data class InboxTopic(val id: String, val name: String)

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

enum class SearchState { Running, Done, Stopped }

/** How far a search has looked: [searched] messages, back to [oldestMs]. */
@Immutable
data class SearchProgress(val state: SearchState, val searched: Int, val oldestMs: Long?)

/** Why the list is empty, which says what it teaches. */
enum class InboxEmpty { NoTopics, AllMuted, NoMessages, NothingUnread, NoMatches }

@Immutable
data class InboxUiState(
    val topics: List<InboxTopic> = emptyList(),
    val filter: InboxFilter = InboxFilter(),
    val query: String = "",
    val rows: List<InboxRow> = emptyList(),
    val count: Int = 0,
    val more: Boolean = false,
    val opening: Boolean = true,
    val loadingOlder: Boolean = false,
    val olderError: UiMessage? = null,
    val deleteError: UiMessage? = null,
    val live: LiveState = LiveState.Connecting,
    val search: SearchProgress? = null,
    val empty: InboxEmpty? = null,
    /** The topic the empty list's `whsp pub` example names. */
    val exampleTopic: String? = null,
) {
    val searching: Boolean get() = search != null

    /** The name of the topic filtered by, if one is. */
    val topicName: String? get() = filter.topic?.let { id -> topics.firstOrNull { it.id == id }?.name }
}
