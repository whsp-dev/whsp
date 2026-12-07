package dev.whsp.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** What an inbox list on screen shows: the messages its [filter] keeps (topic, high only) that have every one of [terms]. */
data class InboxShown(val filter: CacheFilter = CacheFilter.Everything, val terms: List<String> = emptyList()) {
    /** Whether [message] would join the list as it arrives. */
    fun shows(message: OpenedMessage): Boolean = filter.matches(message.relay) && matchesSearch(message.payload, terms)
}

/**
 * Which inbox lists are on screen, and what each shows (docs/MOBILE.md, A6): a message the reader sees arrive in one needs no
 * notification, and one its filters or search leave out does. A list says so while it's started, on a phone's inbox or a tablet's
 * list pane beside a message, and not on any other screen, in the background, or locked. Each list that's composed has its own
 * owner, so one leaving while another arrives (a screen sliding, the panes changing) doesn't hide the other.
 */
class InboxVisibility {
    private val owners = MutableStateFlow<Map<Any, InboxShown>>(emptyMap())

    /** Whether any inbox list is on screen. */
    val showing: Boolean get() = owners.value.isNotEmpty()

    /** The list held by [owner] is on screen, showing [what]. */
    fun show(owner: Any, what: InboxShown) = owners.update { it + (owner to what) }

    /** The list held by [owner] has left the screen. */
    fun hide(owner: Any) = owners.update { it - owner }

    /** Whether [message] arrives in a list on screen, so it needs no notification. */
    fun hides(message: OpenedMessage): Boolean = owners.value.values.any { it.shows(message) }
}
