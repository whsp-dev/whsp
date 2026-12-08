package dev.whsp.push

import dev.whsp.client.ErrorCode
import dev.whsp.client.LogTag
import dev.whsp.client.ServerRefusal
import dev.whsp.client.Unreachable
import dev.whsp.client.UpdateRequired
import dev.whsp.client.WhspLog
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.NotificationPayload
import dev.whsp.core.PushCrypto
import dev.whsp.core.RelayMessage
import dev.whsp.core.VaultTopic
import dev.whsp.core.Versions
import dev.whsp.core.WebPushPayload
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspCrypto
import kotlinx.coroutines.CancellationException
import kotlin.io.encoding.Base64

/** What [PushReader] asks the server, with the session's token: only what a push didn't bring. */
interface PushFetch {
    /** The newest stored message of [topicId] (docs/PROTOCOL.md §3, History), or null when it has none. */
    suspend fun newest(token: String, topicId: String): RelayMessage?

    /** The account's vault as the server holds it now, or null when it didn't answer in time. */
    suspend fun vault(token: String): EncryptedVaultRecord?
}

/**
 * What a push turned out to say, for the notification that replaces its placeholder: the newest message of the burst, opened on
 * this phone. [title], [subtitle] and [body] are the notification's text ([NoticeText]); [count] is how many messages the burst
 * held. [expired] and [muted] mark a message nobody should be told about (it ran out before it arrived, or its topic was muted
 * since this phone last registered): [unwanted]. An expired message's text is not given.
 */
class PushNotice(
    val messageId: String,
    val topicId: String,
    val title: String,
    val subtitle: String?,
    val body: String?,
    val count: Int,
    val expiresAtMs: Long?,
    val expired: Boolean,
    val muted: Boolean,
) {
    val unwanted: Boolean get() = expired || muted
}

/**
 * This app is too old for the server: the update mark says so, or a push's fetch was refused (`update_required`, needing
 * [minVersion] when it said). "Update whsp" shows in the message's place.
 */
class PushNeedsUpdate(val minVersion: String? = null) : Exception(TOO_OLD)

private const val TOO_OLD = "this version is too old for the server"

/**
 * The Notification Service Extension's work, apart from the system (docs/IOS.md §2.4): a push's blob is opened with this
 * install's push keys ([pushKeys], their keychain item's bytes), and the message in it with its topic's key from the vault the
 * app keeps with its session ([session], that item's bytes). A push too small for its message has none, and the newest of its
 * topic is fetched ([fetch]); a topic the kept vault doesn't know yet (made on another device since the app last ran) is looked
 * for in the server's. Never the password: the kept `vault_data_key` opens the vault.
 *
 * [read] gives null whenever the push can't be shown as its message, whatever the reason (not signed in, a blob that isn't for
 * these keys, no connection for the fetch, a message that doesn't open), and the placeholder stays; but a fetch refused because
 * this version is too old throws [PushNeedsUpdate]. So does a push to an app whose [version] is under the minimum the app
 * keeps as the update mark ([updateMark]): the extension opens most pushes without the server, so a refusal can't tell it.
 */
class PushReader(
    private val session: suspend () -> ByteArray?,
    private val pushKeys: suspend () -> ByteArray?,
    private val fetch: PushFetch,
    private val now: () -> Long,
    private val version: String? = null,
    private val updateMark: suspend () -> String? = { null },
) {
    suspend fun read(blob: String): PushNotice? = try {
        requireCurrent()
        open(blob)
    } catch (
        // Whatever doesn't parse or decrypt (each crypto provider throws its own types) means the same: the placeholder stays.
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        if (e is CancellationException || e is PushNeedsUpdate) throw e
        // The class alone: a parser's message quotes what it read.
        log.w { "a push wasn't read (${e::class.simpleName})" }
        null
    }

    /** Throws [PushNeedsUpdate] while this version is under the update mark. */
    private suspend fun requireCurrent() {
        val minimum = updateMark() ?: return
        if (below(minimum)) throw PushNeedsUpdate(minimum)
    }

    private fun below(minimum: String): Boolean =
        version != null && Versions.isValid(version) && Versions.isValid(minimum) && Versions.isBelow(version, minimum)

    private suspend fun open(blob: String): PushNotice? {
        val keys = pushKeys()?.let(::decodePushKeys) ?: return null.also { log.w { "no push keys on this phone" } }
        val push = wireJson.decodeFromString(WebPushPayload.serializer(), PushCrypto.decrypt(base64Url.decode(blob), keys).decodeToString())
        val kept = session()?.let { keptJson.decodeFromString(KeptSession.serializer(), it.decodeToString()) }
            ?: return null.also { log.i { "a push came with no account open here" } }
        val vaultKey = WhspAccountCrypto.decodeKeyBase64Url(kept.vaultDataKey)
        val topic = topic(push.topicId, kept.vault, vaultKey) ?: remote { fetch.vault(kept.token)?.let { topic(push.topicId, it, vaultKey) } }
        if (topic == null) return null.also { log.i { "a push came for a topic this phone doesn't have" } }
        // A message of another topic than the push names is never shown as this one's.
        val message = push.message?.takeIf { it.topicId == topic.topicId } ?: remote { fetch.newest(kept.token, topic.topicId) } ?: return null
        val payload = WhspCrypto.open(topic.privateKey, topic.topicId, message.ciphertext)
        return notice(message, payload, topic, push.messageCount)
    }

    private fun notice(message: RelayMessage, payload: NotificationPayload, topic: VaultTopic, count: Int): PushNotice {
        val expired = message.expiresAtMs?.let { it <= now() } == true
        val text = noticeText(payload, topic.name)
        return PushNotice(
            messageId = message.id,
            topicId = topic.topicId,
            // An expired message says nothing of itself: its topic alone.
            title = if (expired) topic.name else text.title,
            subtitle = text.subtitle.takeIf { !expired },
            body = text.body.takeIf { !expired },
            count = count.coerceAtLeast(1),
            expiresAtMs = message.expiresAtMs,
            expired = expired,
            muted = topic.muted,
        )
    }

    private suspend fun topic(id: String, vault: EncryptedVaultRecord, key: ByteArray): VaultTopic? =
        WhspAccountCrypto.decryptVault(key, vault.encryptedVault).topics.firstOrNull { it.topicId == id }

    /** What the server answers, or null when it refuses or can't be reached: the push is shown without it. */
    private suspend fun <T> remote(ask: suspend () -> T?): T? = try {
        ask()
    } catch (e: ServerRefusal) {
        log.i { "a push's fetch was refused (${e.code ?: e.status})" }
        if (e.code == ErrorCode.UPDATE_REQUIRED) throw PushNeedsUpdate((e as? UpdateRequired)?.minVersion)
        null
    } catch (e: Unreachable) {
        log.i(e) { "a push's fetch: no connection" }
        null
    }

    private companion object {
        val log = WhspLog.logger(LogTag.PUSH)
        val base64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
        val wireJson = keptJson
    }
}
