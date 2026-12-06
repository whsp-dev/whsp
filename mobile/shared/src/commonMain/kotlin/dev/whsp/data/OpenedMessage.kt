package dev.whsp.data

import androidx.compose.runtime.Immutable
import dev.whsp.client.LogTag
import dev.whsp.client.WhspLog
import dev.whsp.core.NotificationPayload
import dev.whsp.core.RelayMessage
import dev.whsp.core.VaultTopic
import dev.whsp.core.WhspCrypto
import kotlinx.coroutines.CancellationException

/** A message opened with its topic's key: what the relay holds about it, what its sender wrote, and whether it's been read here. */
@Immutable
data class OpenedMessage(val relay: RelayMessage, val payload: NotificationPayload, val read: Boolean) {
    val id: String get() = relay.id
    val topicId: String get() = relay.topicId
}

/**
 * Opens [message] with its topic's private key from [topics] (the vault's, by topic id). Null when the vault has no such topic yet,
 * or the ciphertext won't open with it: such a message is left out of every list, as the web leaves it.
 */
suspend fun openMessage(message: CachedMessage, topics: Map<String, VaultTopic>): OpenedMessage? {
    val topic = topics[message.message.topicId] ?: return null
    return try {
        OpenedMessage(message.message, WhspCrypto.open(topic.privateKey, topic.topicId, message.message.ciphertext), message.read)
    } catch (
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        if (e is CancellationException) throw e
        // A sender with the publish key can write anything: what won't open is skipped, never shown or thrown. The class alone:
        // the message of one that decrypted but didn't parse would quote what the sender wrote.
        openLog.i { "a message that doesn't open was skipped (${e::class.simpleName})" }
        null
    }
}

private val openLog = WhspLog.logger(LogTag.SYNC)
