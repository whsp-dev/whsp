package dev.whsp.data

import dev.whsp.core.RelayMessage
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** The inbox as its screens read it: [InboxSync] in the app, a fake in the ViewModels' tests. */
interface InboxSource {
    /** The live connection while the app is showing. */
    val status: StateFlow<LiveStatus>

    /** Whether the open account's cache has a cursor, so its pages can be read. */
    val ready: StateFlow<Boolean>

    /** What changed, so a list updates in place. */
    val events: SharedFlow<InboxEvent>

    /** Whether the app is showing (the live connection keeps the inbox current then). */
    val foreground: Boolean

    /** The page of messages matching [filter] numbered below [before] (the newest when null), newest first. */
    suspend fun page(filter: CacheFilter, before: Long?): InboxPage

    /** The cached messages with these ids that the server still holds: to open a page again. */
    suspend fun get(ids: Collection<String>): List<CachedMessage>

    /** Marks these messages read on this phone; the server never hears of it. */
    suspend fun markRead(ids: Collection<String>)

    /** Deletes a message on the server and here; one the server no longer has is dropped here too. */
    suspend fun delete(topicId: String, messageId: String)

    /** Fetches what's new once (a push), giving the messages it added. A refusal or no connection is thrown. */
    suspend fun refresh(): List<RelayMessage>
}
