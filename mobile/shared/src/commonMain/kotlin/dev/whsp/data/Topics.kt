package dev.whsp.data

import dev.whsp.client.AccountClient
import dev.whsp.client.ErrorCode
import dev.whsp.client.LogTag
import dev.whsp.client.RelayClient
import dev.whsp.client.ServerRefusal
import dev.whsp.client.TopicNameProblem
import dev.whsp.client.TopicNames
import dev.whsp.client.Unreachable
import dev.whsp.client.VAULT_EDIT_TRIES
import dev.whsp.client.VaultChange
import dev.whsp.client.VaultKeptChanging
import dev.whsp.client.WhspLog
import dev.whsp.core.AccountTopic
import dev.whsp.core.NotificationPayload
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.TopicKind
import dev.whsp.core.TopicVault
import dev.whsp.core.VaultTopic
import dev.whsp.core.WhspCrypto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.time.Clock

/** A name the vault won't take for a topic: blank, too long or already used ([TopicNames]). Nothing was saved. */
class TopicNameRefused(val problem: TopicNameProblem) : Exception(problem.name)

/**
 * A webhook topic's new URL is in the vault, but the server didn't take it ([cause]: no connection, a refusal, a vault that kept
 * changing), so the old one still works there. [Topics.refresh] sends it again.
 */
class NewUrlUnsent(override val cause: Exception) : Exception(cause)

/**
 * The account's paused topics, by id ([ids]): past its plan's topic cap, counted from its oldest, so the server refuses messages
 * to them (`403 topic_disabled`) until the account is under the cap again. [cap] is how many of its topics take messages, the
 * ones not paused; null while none is.
 */
data class PausedTopics(val ids: Set<String> = emptySet(), val cap: Int? = null)

/**
 * The account's topics, as the vault holds them, and the changes the app makes to them (docs/MOBILE.md, A5). Keys are made on the
 * phone and kept in the vault, sealed; the server only registers a topic's id and stores the sealed vault (docs/PROTOCOL.md §4).
 * Failures are thrown as the client throws them ([ServerRefusal], [Unreachable]), a name the vault won't take as
 * [TopicNameRefused], and a vault a newer whsp wrote as [dev.whsp.core.NewerVaultException].
 */
interface Topics {
    /** The vault as this version reads it, or null with no account open. */
    val vault: Flow<TopicVault?>

    /** The topics the server has paused, as it last listed them: none until it has. */
    val paused: StateFlow<PausedTopics>

    /** Fetches the vault again, for a topic made or changed on another device, and which topics are paused; never throws. */
    suspend fun refresh()

    /**
     * Asks the server again which topics are paused, and nothing else: a screen showing them come back to the front, after a plan
     * changed elsewhere (paid for on the web). Never throws.
     */
    suspend fun refreshPaused()

    /**
     * Makes a topic called [name] (trimmed) and saves it in the vault; the new topic. It receives messages sealed by their senders,
     * or, [webhook], posted to its URL and sealed by the server as they arrive (design/webhooks.md): fixed for its life.
     */
    suspend fun add(name: String, webhook: Boolean = false): VaultTopic

    /** Webhook topic [topicId]'s URL for its [webhookToken], on this server: what an app posts to. */
    fun webhookUrl(webhookToken: String): String

    /**
     * Gives webhook topic [topicId] a new URL: made here, kept in the vault for every device, then given to the server, and the old
     * one stops at once. Saved but not given to the server, it throws [NewUrlUnsent].
     */
    suspend fun newWebhookUrl(topicId: String)

    /** Names topic [topicId] [name]; nothing when it's already so named or was deleted elsewhere. */
    suspend fun rename(topicId: String, name: String)

    /** Mutes or unmutes topic [topicId] on every device: a preference in the vault, which the server never sees. */
    suspend fun setMuted(topicId: String, muted: Boolean)

    /** Takes topic [topicId] out of the vault, then off the account, which deletes the messages the server holds for it. */
    suspend fun delete(topicId: String)

    /**
     * Seals a message to topic [topicId] here, with its publish key, and sends only the ciphertext, [priority] and how long to keep
     * it, [ttlSeconds] (the server shortens one past the account's longest). It arrives in the inbox like any other. Reads the vault only, so a newer whsp's vault sends too.
     * To a webhook topic it posts the documented JSON to the topic's URL instead, as any app would, for the server to seal.
     */
    suspend fun send(topicId: String, title: String?, body: String, priority: Int, ttlSeconds: Int)
}

private val log = WhspLog.logger(LogTag.SESSION)

/** The statuses that refuse a request as asked: asking again gets the same answer. */
private val CLIENT_ERRORS = 400..499

/**
 * The 4xx refusals that aren't about a topic: a session the server no longer accepts, a vault another device moved on, and an app
 * too old for the server (`update_required`, written out until this branch has `ErrorCode.UPDATE_REQUIRED`).
 */
private val NOT_ABOUT_THE_TOPIC = setOf(ErrorCode.INVALID_TOKEN, ErrorCode.VAULT_CONFLICT, UPDATE_REQUIRED)

private const val UPDATE_REQUIRED = "update_required"

/**
 * [Topics] for the account open in [session], over [api]; tests are sent through [relay]. In [scope], for as long as it runs, it
 * follows the session: locked or signed out, no topic is paused any more; unlocked again, the paused ones are listed anew.
 */
class AccountTopics(
    private val session: AccountSession,
    private val api: AccountClient,
    private val relay: RelayClient,
    scope: CoroutineScope,
    private val clock: Clock = Clock.System,
) : Topics {
    override val vault: Flow<TopicVault?> = session.state.map { (it as? SessionState.Unlocked)?.vault }.distinctUntilChanged()

    private val pausedNow = MutableStateFlow(PausedTopics())
    override val paused: StateFlow<PausedTopics> = pausedNow.asStateFlow()

    init {
        scope.launch {
            // The account open as this starts: already listed, or about to be, by the screen that asked for these topics.
            var open = (session.state.value as? SessionState.Unlocked)?.accountId
            session.state.map { (it as? SessionState.Unlocked)?.accountId }.distinctUntilChanged().collect { id ->
                if (id != open) pausedNow.value = PausedTopics()
                if (id != null && id != open) listQuietly()
                open = id
            }
        }
    }

    override suspend fun refreshPaused() {
        listQuietly()
    }

    /**
     * Fetches the vault, then lists the server's topics, which says which are paused, and gives the server every webhook token the
     * vault holds that it lacks (a new URL whose call failed after the vault took it, here or on another device). Never throws.
     */
    override suspend fun refresh() {
        session.refreshVault()
        val held = listQuietly() ?: return
        syncWebhooksQuietly(held)
    }

    /** The server's topics, noting which are paused; null when they couldn't be listed. */
    private suspend fun listQuietly(): List<AccountTopic>? {
        val account = session.account
        if (account == null) {
            pausedNow.value = PausedTopics()
            return null
        }
        return try {
            api.topics(account.token).also { listed ->
                val ids = listed.filter { it.disabled }.mapTo(mutableSetOf()) { it.topicId }
                // Locked or signed out meanwhile, the list belongs to an account no longer open: it isn't shown.
                if (session.account === account) pausedNow.value = PausedTopics(ids, (listed.size - ids.size).takeIf { ids.isNotEmpty() })
            }
        } catch (e: Unreachable) {
            log.i(e) { "the server's topics couldn't be listed: no connection" }
            null
        } catch (e: ServerRefusal) {
            log.i(e) { "the server's topics couldn't be listed" }
            null
        }
    }

    /**
     * A sealed topic's id is registered to the account before the topic goes into the vault, as the CLI and the web do, so every
     * topic in the vault is one the relay carries; if the vault isn't saved, the registration goes again. A webhook topic is the
     * other way round: its token, made here, is saved in the vault before the server hears of it, so the URL is never the server's
     * alone. Only a refusal of the topic itself ([refusesTopic]: a cap reached, a token taken) takes it out of the vault again;
     * anything else (no connection, a server error, a session ended, an app too old) leaves it there for the next [refresh] to
     * give the server, as every client does.
     */
    override suspend fun add(name: String, webhook: Boolean): VaultTopic {
        val trimmed = name.trim()
        checkName(currentTopics(), trimmed, null)
        val keys = WhspCrypto.generateTopicKeyPair()
        val sealed = VaultTopic(
            topicId = keys.topicId,
            name = trimmed,
            publicKey = keys.publicKey,
            privateKey = keys.privateKey,
            createdAtMs = clock.now().toEpochMilliseconds(),
        )
        if (webhook) {
            val topic = sealed.copy(kind = TopicKind.WEBHOOK, webhookToken = WhspCrypto.newWebhookToken())
            saveNew(topic)
            try {
                syncWebhook(topic.topicId)
            } catch (e: ServerRefusal) {
                // No URL was given out yet, so a topic the server won't carry comes out of the vault rather than stay there.
                if (refusesTopic(e)) {
                    removeQuietly(topic.topicId)
                    unregisterQuietly(token(), topic.topicId)
                }
                throw e
            }
            return topic
        }
        val token = token()
        api.registerTopic(token, keys.topicId)
        try {
            saveNew(sealed)
        } catch (
            // Whatever kept the topic out of the vault (a name taken meanwhile, no connection), its registration goes too, or it
            // would hold a place on the account no device can see.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            if (e is CancellationException) throw e
            unregisterQuietly(token, sealed.topicId)
            throw e
        }
        return sealed
    }

    private suspend fun saveNew(topic: VaultTopic) {
        session.editVault { current ->
            checkName(current.topics, topic.name, null)
            VaultChange.Add(topic)
        }
    }

    override fun webhookUrl(webhookToken: String): String = api.webhookUrl(webhookToken)

    /**
     * Makes the new token here and saves it in the vault, then gives it to the server, which stops the old URL. When the server
     * can't be told, the new URL is safe in the vault and the next [refresh] sends it ([NewUrlUnsent]).
     */
    override suspend fun newWebhookUrl(topicId: String) {
        val made = WhspCrypto.newWebhookToken()
        session.editVault { current ->
            VaultChange.SetWebhookToken(topicId, made).takeIf { current.topics.any { it.topicId == topicId && it.isWebhook } }
        } ?: return
        try {
            syncWebhook(topicId)
        } catch (e: Unreachable) {
            throw NewUrlUnsent(e)
        } catch (e: ServerRefusal) {
            // A session the server ended has locked ([syncWebhook]): that's what's said, not a URL waiting to be sent.
            if (e.code == ErrorCode.INVALID_TOKEN) throw e
            throw NewUrlUnsent(e)
        } catch (e: VaultKeptChanging) {
            throw NewUrlUnsent(e)
        }
    }

    /**
     * Gives the server the token webhook topic [topicId] has in the vault, registering the topic if the server doesn't hold it;
     * nothing when it has that token. Sent with the revision the token was read at: when the vault changed meanwhile
     * (`409 vault_conflict`), it's read again and the newest token sent, up to [VAULT_EDIT_TRIES] times. A topic gone from the
     * vault, or one without a token, has nothing to send.
     */
    private suspend fun syncWebhook(topicId: String, held: List<AccountTopic>? = null) {
        var listed = held
        repeat(VAULT_EDIT_TRIES) { attempt ->
            val snapshot = session.vaultSnapshot(fresh = attempt > 0)
            val topic = snapshot.topics.firstOrNull { it.topicId == topicId && it.isWebhook } ?: return
            val token = topic.webhookToken ?: return
            try {
                val server = (listed ?: api.topics(token())).firstOrNull { it.topicId == topicId }
                when {
                    server == null -> api.registerWebhookTopic(token(), topicId, topic.publicKey, token, snapshot.revision)
                    server.webhookTokenHash != WhspCrypto.webhookTokenHash(token) -> api.setWebhookToken(token(), topicId, token, snapshot.revision)
                }
                return
            } catch (e: ServerRefusal) {
                if (e.code != ErrorCode.VAULT_CONFLICT) {
                    // A refused token locks the session, as every other request's does.
                    session.refused(e)
                    throw e
                }
                listed = null
            }
        }
        throw VaultKeptChanging(VAULT_EDIT_TRIES)
    }

    /** [syncWebhook] for every webhook topic in the vault, against one listing of the server's topics ([held]). Never throws. */
    private suspend fun syncWebhooksQuietly(held: List<AccountTopic>) {
        try {
            val hooks = session.vaultSnapshot(fresh = false).topics.filter { it.isWebhook && it.webhookToken != null }
            hooks.forEach { syncWebhook(it.topicId, held) }
        } catch (e: Unreachable) {
            log.i(e) { "webhook tokens couldn't be checked: no connection" }
        } catch (e: ServerRefusal) {
            log.i(e) { "webhook tokens couldn't be given to the server" }
        } catch (e: VaultKeptChanging) {
            log.i(e) { "webhook tokens: the vault kept changing" }
        } catch (
            // It runs unattended as topics load, like the vault's refresh: a vault this app can't read leaves the tokens as they are.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            if (e is CancellationException) throw e
            log.w(e) { "webhook tokens couldn't be checked" }
        }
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

    /**
     * Out of the vault first, then unregistered: even when another device took it out, one that stopped before unregistering leaves
     * this to do. Out of the vault, it's deleted: nothing can read it any more, so an unregistering that fails is let go, and what
     * the server still sends it is never opened. With topics paused, deleting one that takes messages turns on the oldest paused one:
     * they're listed anew.
     */
    override suspend fun delete(topicId: String) {
        session.editVault { current -> VaultChange.Remove(topicId).takeIf { current.topics.any { it.topicId == topicId } } }
        try {
            api.unregisterTopic(token(), topicId)
        } catch (e: CancellationException) {
            throw e
        } catch (
            // Any failure: the topic is gone either way, and the server's registration is all that's left of it.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            log.i(e) { "a deleted topic couldn't be unregistered: let go" }
        }
        if (pausedNow.value.ids.isNotEmpty()) listQuietly()
    }

    /** A topic the server says is paused is listed anew, so the list shows it paused too. */
    override suspend fun send(topicId: String, title: String?, body: String, priority: Int, ttlSeconds: Int) {
        try {
            sendTo(topicId, title, body, priority, ttlSeconds)
        } catch (e: ServerRefusal) {
            if (e.code == ErrorCode.TOPIC_DISABLED) listQuietly()
            throw e
        }
    }

    private suspend fun sendTo(topicId: String, title: String?, body: String, priority: Int, ttlSeconds: Int) {
        val topic = currentTopics().firstOrNull { it.topicId == topicId } ?: throw NoSuchElementException(topicId)
        if (topic.isWebhook) {
            // The topic's screen offers a test only with a URL to post to: a vault without one gets New URL first.
            try {
                relay.publishWebhook(checkNotNull(topic.webhookToken), title, body, priority, ttlSeconds)
            } catch (e: ServerRefusal) {
                // A URL the server no longer knows was most likely replaced on another device: fetch the vault, so its new one shows.
                if (e.code == ErrorCode.UNKNOWN_TOPIC) refresh()
                throw e
            }
            return
        }
        val payload = NotificationPayload(title = title, body = body, priority = priority, sentAtMs = clock.now().toEpochMilliseconds())
        relay.publish(
            topicId,
            PublishEnvelope(ciphertext = WhspCrypto.seal(topic.publicKey, payload), ttlSeconds = ttlSeconds, priority = priority),
        )
    }

    private fun currentTopics(): List<VaultTopic> = (session.state.value as? SessionState.Unlocked)?.vault?.topics.orEmpty()

    private fun token(): String = checkNotNull(session.account).token

    private fun checkName(topics: List<VaultTopic>, name: String, exceptId: String?) {
        TopicNames.problem(topics, name, exceptId)?.let { throw TopicNameRefused(it) }
    }

    /** Whether [e] refuses the topic itself, so asking again gets the same answer: a 4xx not about the session or the app. */
    private fun refusesTopic(e: ServerRefusal): Boolean = e.status in CLIENT_ERRORS && e.code !in NOT_ABOUT_THE_TOPIC

    /** Takes a new topic the server wouldn't carry out of the vault again; what brought this about is what gets reported. */
    private suspend fun removeQuietly(topicId: String) {
        try {
            session.editVault { current -> VaultChange.Remove(topicId).takeIf { current.topics.any { it.topicId == topicId } } }
        } catch (e: Unreachable) {
            log.i(e) { "a new webhook topic stays in the vault: no connection" }
        } catch (e: ServerRefusal) {
            log.i(e) { "a new webhook topic stays in the vault: refused" }
        } catch (e: VaultKeptChanging) {
            log.i(e) { "a new webhook topic stays in the vault: it kept changing" }
        }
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
