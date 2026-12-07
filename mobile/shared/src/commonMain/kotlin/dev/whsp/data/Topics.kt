package dev.whsp.data

import dev.whsp.client.AccountClient
import dev.whsp.client.LogTag
import dev.whsp.client.RelayClient
import dev.whsp.client.ServerRefusal
import dev.whsp.client.TopicNameProblem
import dev.whsp.client.TopicNames
import dev.whsp.client.Unreachable
import dev.whsp.client.VaultChange
import dev.whsp.client.WhspLog
import dev.whsp.core.NotificationPayload
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.TopicVault
import dev.whsp.core.VaultTopic
import dev.whsp.core.WhspCrypto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.time.Clock

/** A name the vault won't take for a topic: blank, too long or already used ([TopicNames]). Nothing was saved. */
class TopicNameRefused(val problem: TopicNameProblem) : Exception(problem.name)

/**
 * The account's topics, as the vault holds them, and the changes the app makes to them (docs/MOBILE.md, A5). Keys are made on the
 * phone and kept in the vault, sealed; the server only registers a topic's id and stores the sealed vault (docs/PROTOCOL.md §4).
 * Failures are thrown as the client throws them ([ServerRefusal], [Unreachable]), a name the vault won't take as
 * [TopicNameRefused], and a vault a newer whsp wrote as [dev.whsp.core.NewerVaultException].
 */
interface Topics {
    /** The vault as this version reads it, or null with no account open. */
    val vault: Flow<TopicVault?>

    /** Fetches the vault again, for a topic made or changed on another device; never throws. */
    suspend fun refresh()

    /** Makes a topic called [name] (trimmed) and saves it in the vault; the new topic. */
    suspend fun add(name: String): VaultTopic

    /** Names topic [topicId] [name]; nothing when it's already so named or was deleted elsewhere. */
    suspend fun rename(topicId: String, name: String)

    /** Mutes or unmutes topic [topicId] on every device: a preference in the vault, which the server never sees. */
    suspend fun setMuted(topicId: String, muted: Boolean)

    /** Takes topic [topicId] out of the vault, then off the account, which deletes the messages the server holds for it. */
    suspend fun delete(topicId: String)

    /**
     * Seals a message to topic [topicId] here, with its publish key, and sends only the ciphertext and [priority], kept for the
     * server's default lifetime. It arrives in the inbox like any other. Reads the vault only, so a newer whsp's vault sends too.
     */
    suspend fun send(topicId: String, title: String?, body: String, priority: Int)
}

private val log = WhspLog.logger(LogTag.SESSION)

/** [Topics] for the account open in [session], over [api]; tests are sent through [relay]. */
class AccountTopics(
    private val session: AccountSession,
    private val api: AccountClient,
    private val relay: RelayClient,
    private val clock: Clock = Clock.System,
) : Topics {
    override val vault: Flow<TopicVault?> = session.state.map { (it as? SessionState.Unlocked)?.vault }.distinctUntilChanged()

    override suspend fun refresh() = session.refreshVault()

    /**
     * Registers the new topic's id to the account before it goes into the vault, as the CLI and the web do, so every topic in the
     * vault is one the relay carries; if the vault isn't saved, the registration goes again.
     */
    override suspend fun add(name: String): VaultTopic {
        val trimmed = name.trim()
        checkName(currentTopics(), trimmed, null)
        val keys = WhspCrypto.generateTopicKeyPair()
        val topic = VaultTopic(
            topicId = keys.topicId,
            name = trimmed,
            publicKey = keys.publicKey,
            privateKey = keys.privateKey,
            createdAtMs = clock.now().toEpochMilliseconds(),
        )
        val token = token()
        api.registerTopic(token, topic.topicId)
        try {
            session.editVault { current ->
                checkName(current.topics, trimmed, null)
                VaultChange.Add(topic)
            }
        } catch (
            // Whatever kept the topic out of the vault (a name taken meanwhile, no connection), its registration goes too, or it
            // would hold a place on the account no device can see.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            if (e is CancellationException) throw e
            unregisterQuietly(token, topic.topicId)
            throw e
        }
        return topic
    }

    override suspend fun rename(topicId: String, name: String) {
        session.editVault { current ->
            val topic = current.topics.firstOrNull { it.topicId == topicId } ?: return@editVault null
            if (topic.name == name.trim()) return@editVault null
            checkName(current.topics, name, topicId)
            VaultChange.Rename(topicId, name)
        }
    }

    override suspend fun setMuted(topicId: String, muted: Boolean) {
        session.editVault { current ->
            VaultChange.SetMuted(topicId, muted).takeIf { current.topics.any { it.topicId == topicId && it.muted != muted } }
        }
    }

    /** Out of the vault first, then unregistered: even when another device took it out, one that stopped before unregistering leaves this to do. */
    override suspend fun delete(topicId: String) {
        session.editVault { current -> VaultChange.Remove(topicId).takeIf { current.topics.any { it.topicId == topicId } } }
        api.unregisterTopic(token(), topicId)
    }

    override suspend fun send(topicId: String, title: String?, body: String, priority: Int) {
        val topic = currentTopics().firstOrNull { it.topicId == topicId } ?: throw NoSuchElementException(topicId)
        val payload = NotificationPayload(title = title, body = body, priority = priority, sentAtMs = clock.now().toEpochMilliseconds())
        relay.publish(topicId, PublishEnvelope(ciphertext = WhspCrypto.seal(topic.publicKey, payload), priority = priority))
    }

    private fun currentTopics(): List<VaultTopic> = (session.state.value as? SessionState.Unlocked)?.vault?.topics.orEmpty()

    private fun token(): String = checkNotNull(session.account).token

    private fun checkName(topics: List<VaultTopic>, name: String, exceptId: String?) {
        TopicNames.problem(topics, name, exceptId)?.let { throw TopicNameRefused(it) }
    }

    private suspend fun unregisterQuietly(token: String, topicId: String) {
        try {
            api.unregisterTopic(token, topicId)
        } catch (e: Unreachable) {
            // The failure that brought us here is what's shown; an orphan registration only counts against the account's cap.
            log.i(e) { "a topic that didn't reach the vault couldn't be unregistered" }
        } catch (e: ServerRefusal) {
            log.i(e) { "a topic that didn't reach the vault couldn't be unregistered" }
        }
    }
}
