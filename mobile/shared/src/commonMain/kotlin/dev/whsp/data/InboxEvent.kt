package dev.whsp.data

import dev.whsp.core.RelayMessage

/** What changed in the cache, as the web's inbox tells its feed (web/src/lib/app/inbox.svelte.ts), so a list updates in place. */
sealed interface InboxEvent {
    /** New messages, oldest first. */
    data class Added(val messages: List<RelayMessage>) : InboxEvent

    /** Messages the server no longer holds, and topics that left the account (by topic id, with the seq they left at). */
    data class Removed(val ids: Set<String>, val topics: Map<String, Long>) : InboxEvent

    /** Messages read on this phone. */
    data class Read(val ids: Set<String>) : InboxEvent

    /** The cache was filled afresh (a first page, or after an expired cursor): read it again from the top. */
    data object Reset : InboxEvent
}

/** A page of a list, newest first, and whether older messages are left. */
data class InboxPage(val messages: List<CachedMessage>, val more: Boolean)
