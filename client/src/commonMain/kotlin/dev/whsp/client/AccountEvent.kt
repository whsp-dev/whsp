package dev.whsp.client

import dev.whsp.core.LiveEvent
import dev.whsp.core.RelayMessage
import dev.whsp.core.RemovedEvent
import dev.whsp.core.SyncPage
import dev.whsp.core.SyncedEvent
import dev.whsp.core.TopicRemovedEvent
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * A change on a connection that follows the account ([AccountClient.follow]): a [RelayMessage], [RemovedEvent] or
 * [TopicRemovedEvent] to apply, or the [SyncedEvent] that ends the replay. [cursor] is its `seq`: what to save once it's applied,
 * and to reconnect from.
 */
data class AccountEvent(val event: LiveEvent, val cursor: Long) {
    companion object {
        /** The change the frame [text] is, or null for one that carries no cursor (`pong`, a `type` this client doesn't know). */
        fun of(text: String): AccountEvent? {
            val event = try {
                whspJson.decodeFromString(LiveEvent.serializer(), text)
            } catch (e: IllegalArgumentException) {
                // SerializationException is one too: a frame of a newer type, or not an event at all, is skipped.
                socketLog.d { "skipped a frame that isn't a change this client reads (${e::class.simpleName})" }
                return null
            }
            return cursorOf(event)?.let { AccountEvent(event, it) }
        }

        private fun cursorOf(event: LiveEvent): Long? = when (event) {
            is RelayMessage -> event.seq
            is RemovedEvent -> event.seq
            is TopicRemovedEvent -> event.seq
            is SyncedEvent -> event.seq
            else -> null
        }
    }
}

/** A sync page as it comes, its changes still JSON, so one of a `type` this client doesn't know can be left out. */
@Serializable
private class RawSyncPage(val changes: List<JsonElement>, val cursor: Long, val more: Boolean)

/** The serial names of the [LiveEvent]s this client knows (`message`, `removed` …), from the sealed serializer. */
private val knownTypes: Set<String> = LiveEvent.serializer().descriptor.getElementDescriptor(1).let { types ->
    (0 until types.elementsCount).map(types::getElementName).toSet()
}

/** A `GET /v1/account/sync` answer: a change of a `type` this client doesn't know is left out, as a client skips it. */
internal fun decodeSyncPage(body: String): SyncPage {
    val raw = whspJson.decodeFromString(RawSyncPage.serializer(), body)
    val changes = raw.changes.mapNotNull { change ->
        try {
            whspJson.decodeFromJsonElement(LiveEvent.serializer(), change)
        } catch (e: SerializationException) {
            val type = ((change as? JsonObject)?.get("type") as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (type == null || type in knownTypes) throw e
            WhspLog.logger(LogTag.SYNC).d { "skipped a change of a type this client doesn't know ($type)" }
            null
        }
    }
    return SyncPage(changes, raw.cursor, raw.more)
}
