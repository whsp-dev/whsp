package dev.whsp.data

import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.client.TopicNameProblem
import dev.whsp.client.Unreachable
import dev.whsp.client.VaultKeptChanging
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspCrypto
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val ROUNDS = 1000
private const val EMAIL = "alice@example.com"

/** The topics repository over a real [AccountSession] and the in-memory server: what's registered, what's saved, and in what order. */
class AccountTopicsTest {
    private val server = FakeServer()
    private val store = MemorySecretStore()

    private suspend fun CoroutineScope.signedUp(): Pair<AccountSession, AccountTopics> {
        val session = AccountSession(server.client, store, MemoryPreferences(), this, iterations = ROUNDS)
        session.state.first { it != SessionState.Starting }
        session.signUp(EMAIL, "correct horse battery staple", captchaToken = null)
        session.recoveryKeySaved()
        return session to AccountTopics(session, server.client, server.relay, this)
    }

    private fun AccountSession.topics() = assertIs<SessionState.Unlocked>(state.value).vault.topics

    /** The vault the server holds, opened with the session's key: what another device would read. */
    private suspend fun AccountSession.saved() =
        WhspAccountCrypto.decryptVault(checkNotNull(account).vaultDataKey, server.client.vault(checkNotNull(account).token).encryptedVault).topics

    @Test
    fun `a topic added is registered and saved in the vault with its keys made here`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        val topic = topics.add("  backups ")
        assertEquals("backups", topic.name)
        assertTrue(topic.privateKey.isNotEmpty())
        assertEquals(setOf(topic.topicId), server.topics.getValue(EMAIL))
        assertEquals(listOf(topic), session.topics())
        assertEquals(listOf(topic), session.saved())
    }

    @Test
    fun `a name taken ignoring case is refused before anything is registered`() = runTest {
        val (_, topics) = backgroundScope.signedUp()
        topics.add("backups")
        val refused = assertFailsWith<TopicNameRefused> { topics.add("BACKUPS") }
        assertEquals(TopicNameProblem.TAKEN, refused.problem)
        assertEquals(1, server.topics.getValue(EMAIL).size)
    }

    @Test
    fun `a save that meets another device's is made again on the newer vault`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        var saves = 0
        server.beforeVaultPut = { if (++saves == 1) server.saveElsewhere(it) }
        val topic = topics.add("backups")
        assertEquals(2, saves)
        assertEquals(listOf(topic), session.saved())
    }

    @Test
    fun `a vault fetched again during a save never puts back the vault from before it`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        // The read is answered with the vault as it stood when asked, after this phone's save landed.
        server.whileVaultRead = {
            server.whileVaultRead = {}
            topics.add("backups")
        }
        session.refreshVault()
        assertEquals(listOf("backups"), session.topics().map { it.name })
    }

    @Test
    fun `a vault that keeps changing elsewhere leaves the topic unregistered`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        server.beforeVaultPut = { server.saveElsewhere(it) }
        assertFailsWith<VaultKeptChanging> { topics.add("backups") }
        assertEquals(emptySet(), server.topics.getValue(EMAIL))
        assertEquals(emptyList(), session.topics())
    }

    @Test
    fun `a vault save that fails takes the registration back`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        server.vaultPutUnreachable = true
        assertFailsWith<Unreachable> { topics.add("backups") }
        assertEquals(emptySet(), server.topics.getValue(EMAIL))
        assertEquals(emptyList(), session.topics())
    }

    @Test
    fun `the account's topic cap is the server's refusal and nothing is saved`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        server.topicCap = 0
        val refused = assertFailsWith<ServerRefusal> { topics.add("backups") }
        assertEquals(ErrorCode.TOPIC_LIMIT, refused.code)
        assertEquals(emptyList(), session.saved())
    }

    @Test
    fun `rename mute and delete change the vault on the server and here`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        val topic = topics.add("backups")
        topics.rename(topic.topicId, " nightly ")
        topics.setMuted(topic.topicId, muted = true)
        assertEquals(listOf(topic.copy(name = "nightly", muted = true)), session.saved())
        assertEquals(session.saved(), session.topics())

        topics.setMuted(topic.topicId, muted = false)
        assertEquals(false, session.topics().single().muted)

        topics.delete(topic.topicId)
        assertEquals(emptyList(), session.saved())
        assertEquals(emptyList(), session.topics())
        assertEquals(emptySet(), server.topics.getValue(EMAIL))
    }

    @Test
    fun `a topic out of the vault is deleted even when unregistering it fails`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        val topic = topics.add("backups")
        // The server no longer knows it, so unregistering is refused: the delete goes through all the same.
        server.topics.getValue(EMAIL).clear()
        topics.delete(topic.topicId)
        assertEquals(emptyList(), session.saved())
        assertEquals(emptyList(), session.topics())
    }

    @Test
    fun `renaming to a name another topic has is refused`() = runTest {
        val (_, topics) = backgroundScope.signedUp()
        topics.add("backups")
        val ci = topics.add("ci")
        assertEquals(TopicNameProblem.TAKEN, assertFailsWith<TopicNameRefused> { topics.rename(ci.topicId, "Backups") }.problem)
        assertEquals(TopicNameProblem.TOO_LONG, assertFailsWith<TopicNameRefused> { topics.rename(ci.topicId, "x".repeat(65)) }.problem)
    }

    @Test
    fun `a test is sealed here and the relay gets only ciphertext and its priority`() = runTest {
        val (_, topics) = backgroundScope.signedUp()
        val topic = topics.add("backups")
        topics.send(topic.topicId, title = "Nightly", body = "Hello from backups", priority = 4, ttlSeconds = 3_600)
        val (topicId, envelope) = server.published.single()
        assertEquals(topic.topicId, topicId)
        assertEquals(4 to 3_600, envelope.priority to envelope.ttlSeconds)
        assertFalse(envelope.ciphertext.contains("Hello"))
        val opened = WhspCrypto.open(topic.privateKey, topic.topicId, envelope.ciphertext)
        assertEquals("Nightly", opened.title)
        assertEquals("Hello from backups", opened.body)
        assertEquals(4, opened.priority)
    }

    @Test
    fun `a webhook topic is registered with its key and saved with its token`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        val topic = topics.add("front-door", webhook = true)
        assertTrue(topic.isWebhook)
        assertEquals(server.hooks.getValue(topic.topicId), topic.webhookToken)
        assertEquals(listOf(topic), session.saved())
        assertEquals("http://whsp.test/v1/hook/" + topic.webhookToken, topics.webhookUrl(checkNotNull(topic.webhookToken)))
    }

    @Test
    fun `a new url is kept in the vault for every device and the old one stops`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        val topic = topics.add("front-door", webhook = true)
        topics.newWebhookUrl(topic.topicId)
        val token = server.hooks.getValue(topic.topicId)
        assertTrue(token != topic.webhookToken)
        assertEquals(token, session.saved().single().webhookToken)
        assertEquals(token, session.topics().single().webhookToken)
    }

    @Test
    fun `a test to a webhook topic is posted to its url as json`() = runTest {
        val (_, topics) = backgroundScope.signedUp()
        val topic = topics.add("front-door", webhook = true)
        topics.send(topic.topicId, title = null, body = "Opened", priority = 4, ttlSeconds = 3_600)
        assertEquals(emptyList(), server.published)
        assertEquals(topic.topicId to """{"body":"Opened","priority":4,"ttl_seconds":3600}""", server.hooked.single())
    }

    @Test
    fun `a test to a url replaced on another device is refused and the new url is fetched`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        val topic = topics.add("front-door", webhook = true)
        val other = AccountSession(server.client, MemorySecretStore(), MemoryPreferences(), backgroundScope, iterations = ROUNDS)
        other.state.first { it != SessionState.Starting }
        other.signIn(EMAIL, "correct horse battery staple")
        AccountTopics(other, server.client, server.relay, backgroundScope).newWebhookUrl(topic.topicId)

        val refused = assertFailsWith<ServerRefusal> { topics.send(topic.topicId, title = null, body = "Opened", priority = 3, ttlSeconds = 3_600) }
        assertEquals(ErrorCode.UNKNOWN_TOPIC, refused.code)
        assertEquals(server.hooks.getValue(topic.topicId), session.topics().single().webhookToken)
    }

    @Test
    fun `a new webhook topic is in the vault before its token reaches the server`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        var savedFirst = emptyList<String?>()
        server.beforeHookSent = { savedFirst = session.topics().map { it.webhookToken } }
        val topic = topics.add("front-door", webhook = true)
        assertEquals(listOf(topic.webhookToken), savedFirst)
        assertTrue(WhspCrypto.isValidWebhookToken(checkNotNull(topic.webhookToken)))
        assertEquals(listOf(topic.topicId to topic.webhookToken), server.hookSent)
        assertEquals(listOf(topic), session.saved())
        topics.refresh()
        assertEquals(1, server.hookSent.size)
    }

    @Test
    fun `a token sent from a vault another device moved on is sent again from the newer one`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        server.beforeHookSent = { if (server.hookSent.size == 1) server.saveElsewhere(it) }
        val topic = topics.add("front-door", webhook = true)
        assertEquals(2, server.hookSent.size)
        assertEquals(topic.webhookToken, server.hooks.getValue(topic.topicId))
        assertEquals(listOf(topic), session.saved())
    }

    @Test
    fun `a new webhook topic the server refuses comes out of the vault`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        server.hookRefusal = ErrorCode.WEBHOOK_TOKEN_TAKEN
        val refused = assertFailsWith<ServerRefusal> { topics.add("front-door", webhook = true) }
        assertEquals(ErrorCode.WEBHOOK_TOKEN_TAKEN, refused.code)
        assertEquals(emptyList(), session.saved())
        assertEquals(emptyList(), session.topics())
        assertEquals(emptySet(), server.topics[EMAIL].orEmpty())
    }

    @Test
    fun `a new webhook topic the server can't be asked about stays in the vault and goes to it as topics load`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        // The vault save gets through; what follows it doesn't.
        server.afterVaultPut = { server.unreachable = true }
        assertFailsWith<Unreachable> { topics.add("front-door", webhook = true) }
        server.afterVaultPut = {}
        server.unreachable = false
        val topic = session.saved().single()
        assertEquals(listOf(topic), session.topics())
        assertTrue(server.hooks.isEmpty())
        topics.refresh()
        assertEquals(topic.webhookToken, server.hooks.getValue(topic.topicId))
    }

    @Test
    fun `a new webhook topic refused as the app is too old stays in the vault`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        server.hookRefusal = "update_required"
        server.hookRefusalStatus = HttpStatusCode.fromValue(426)
        val refused = assertFailsWith<ServerRefusal> { topics.add("front-door", webhook = true) }
        assertEquals("update_required", refused.code)
        val topic = session.saved().single()
        assertEquals(listOf(topic), session.topics())

        server.hookRefusal = null
        topics.refresh()
        assertEquals(topic.webhookToken, server.hooks.getValue(topic.topicId))
    }

    @Test
    fun `a new webhook topic whose session ended stays in the vault and locks`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        // A copy: locking wipes the session's own.
        val key = checkNotNull(session.account).vaultDataKey.copyOf()
        server.afterVaultPut = { server.revokeAll() }
        val refused = assertFailsWith<ServerRefusal> { topics.add("front-door", webhook = true) }
        assertEquals(ErrorCode.INVALID_TOKEN, refused.code)
        assertEquals(SessionState.Locked(EMAIL, expired = true), session.state.value)
        val kept = WhspAccountCrypto.decryptVault(key, server.vaultOf(EMAIL).encryptedVault).topics
        assertEquals(listOf("front-door"), kept.map { it.name })
    }

    @Test
    fun `a new url whose session ended locks instead of waiting to be sent`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        val topic = topics.add("front-door", webhook = true)
        server.afterVaultPut = { server.revokeAll() }
        val refused = assertFailsWith<ServerRefusal> { topics.newWebhookUrl(topic.topicId) }
        assertEquals(ErrorCode.INVALID_TOKEN, refused.code)
        assertEquals(SessionState.Locked(EMAIL, expired = true), session.state.value)
    }

    @Test
    fun `a new url the server refuses stays in the vault and the old one works until topics load`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        val topic = topics.add("front-door", webhook = true)
        for (code in listOf(ErrorCode.WEBHOOK_TOKEN_TAKEN, ErrorCode.WEBHOOK_TOKEN_DIFFERS)) {
            server.hookRefusal = code
            val unsent = assertFailsWith<NewUrlUnsent> { topics.newWebhookUrl(topic.topicId) }
            assertEquals(code, assertIs<ServerRefusal>(unsent.cause).code)
        }
        val made = session.saved().single().webhookToken
        assertTrue(made != topic.webhookToken)
        assertEquals(made, session.topics().single().webhookToken)
        assertEquals(topic.webhookToken, server.hooks.getValue(topic.topicId))

        server.hookRefusal = null
        topics.refresh()
        assertEquals(made, server.hooks.getValue(topic.topicId))
    }

    @Test
    fun `a new url made without a connection to the server is unsent`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        val topic = topics.add("front-door", webhook = true)
        // The vault save gets through; what follows it doesn't.
        server.beforeVaultPut = { server.unreachable = true }
        val unsent = assertFailsWith<NewUrlUnsent> { topics.newWebhookUrl(topic.topicId) }
        assertIs<Unreachable>(unsent.cause)
        server.unreachable = false
        assertTrue(session.saved().single().webhookToken != topic.webhookToken)
    }

    @Test
    fun `a webhook topic the server lost is registered again as topics load`() = runTest {
        val (_, topics) = backgroundScope.signedUp()
        val topic = topics.add("front-door", webhook = true)
        server.topics.getValue(EMAIL).clear()
        server.hooks.clear()
        val listed = server.topicsListed
        topics.refresh()
        assertEquals(listed + 1, server.topicsListed)
        assertEquals(topic.webhookToken, server.hooks.getValue(topic.topicId))
    }

    @Test
    fun `topics load with one listing of the server's topics`() = runTest {
        val (_, topics) = backgroundScope.signedUp()
        topics.add("backups")
        topics.refresh()
        assertEquals(1, server.topicsListed)
    }

    @Test
    fun `topics past the plan's cap show as paused once topics load`() = runTest {
        val (_, topics) = backgroundScope.signedUp()
        val old = topics.add("backups")
        val new = topics.add("nas")
        assertEquals(PausedTopics(), topics.paused.value)
        server.topicTake = 1
        topics.refresh()
        assertEquals(PausedTopics(setOf(new.topicId), cap = 1), topics.paused.value)
        assertFalse(old.topicId in topics.paused.value.ids)
    }

    @Test
    fun `asking for the paused topics again shows a plan grown elsewhere`() = runTest {
        val (_, topics) = backgroundScope.signedUp()
        topics.add("backups")
        val new = topics.add("nas")
        server.topicTake = 1
        topics.refreshPaused()
        assertEquals(setOf(new.topicId), topics.paused.value.ids)
        server.topicTake = null
        topics.refreshPaused()
        assertEquals(PausedTopics(), topics.paused.value)
    }

    @Test
    fun `locking forgets the paused topics and unlocking lists them again`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        topics.add("backups")
        val new = topics.add("nas")
        server.topicTake = 1
        topics.refreshPaused()
        assertEquals(setOf(new.topicId), topics.paused.value.ids)
        session.lock()
        assertEquals(PausedTopics(), topics.paused.first { it.ids.isEmpty() })
        session.signIn(EMAIL, "correct horse battery staple")
        assertEquals(setOf(new.topicId), topics.paused.first { it.ids.isNotEmpty() }.ids)
    }

    @Test
    fun `signing out forgets the paused topics`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        topics.add("backups")
        topics.add("nas")
        server.topicTake = 1
        topics.refreshPaused()
        session.signOut()
        assertEquals(PausedTopics(), topics.paused.first { it.ids.isEmpty() })
    }

    @Test
    fun `a send refused as paused lists the topics again`() = runTest {
        val (_, topics) = backgroundScope.signedUp()
        topics.add("backups")
        val new = topics.add("nas")
        server.topicTake = 1
        val refused = assertFailsWith<ServerRefusal> { topics.send(new.topicId, null, "hi", 3, 3_600) }
        assertEquals(ErrorCode.TOPIC_DISABLED, refused.code)
        assertEquals(1, refused.limit)
        assertEquals(setOf(new.topicId), topics.paused.value.ids)
    }

    @Test
    fun `deleting a topic while some are paused turns on the next oldest`() = runTest {
        val (_, topics) = backgroundScope.signedUp()
        val old = topics.add("backups")
        val new = topics.add("nas")
        server.topicTake = 1
        topics.refresh()
        topics.delete(old.topicId)
        assertEquals(PausedTopics(), topics.paused.value)
        topics.send(new.topicId, null, "hi", 3, 3_600)
        assertEquals(new.topicId, server.published.single().first)
    }

    /** Another device of the account, signed in on the same server: its own session and topics. */
    private suspend fun CoroutineScope.otherDevice(): AccountTopics {
        val session = AccountSession(server.client, MemorySecretStore(), MemoryPreferences(), this, iterations = ROUNDS)
        session.state.first { it != SessionState.Starting }
        session.signIn(EMAIL, "correct horse battery staple") {}
        return AccountTopics(session, server.client, server.relay, this)
    }

    /** What [topics] names gone once what was asked of it has run. */
    // runCurrent settles the gone flow, which follows the vault on the test's scheduler.
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun TestScope.goneAfter(topics: AccountTopics): Set<String> {
        topics.suspectsChecked?.join()
        runCurrent()
        return topics.gone.value
    }

    @Test
    fun `a sealed topic the server lost is registered again once topics load`() = runTest {
        val (_, topics) = backgroundScope.signedUp()
        topics.add("backups")
        val lost = topics.add("nas")
        server.topics.getValue(EMAIL).remove(lost.topicId)
        topics.refresh()
        assertEquals(emptySet(), goneAfter(topics))
        assertTrue(lost.topicId in server.topics.getValue(EMAIL))
    }

    @Test
    fun `a topic the server won't take back is gone and leaves with it`() = runTest {
        val (_, topics) = backgroundScope.signedUp()
        topics.add("backups")
        val lost = topics.add("nas")
        server.topics.getValue(EMAIL).remove(lost.topicId)
        // The account is at its cap without it.
        server.topicCap = 1
        topics.refresh()
        assertEquals(setOf(lost.topicId), goneAfter(topics))
        topics.delete(lost.topicId)
        assertEquals(emptySet(), goneAfter(topics))
    }

    @Test
    fun `a topic deleted on another device is never registered again nor named gone`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        val topic = topics.add("backups")
        backgroundScope.otherDevice().delete(topic.topicId)
        // This vault still has it: the inbox hears its removal.
        topics.topicsSuspected(setOf(topic.topicId))
        assertEquals(emptySet(), goneAfter(topics))
        assertEquals(emptyList(), session.topics())
        assertEquals(emptySet(), server.topics.getValue(EMAIL))
    }

    @Test
    fun `a topic the inbox names that a fresh vault still holds is registered again`() = runTest {
        val (_, topics) = backgroundScope.signedUp()
        val topic = topics.add("backups")
        server.topics.getValue(EMAIL).remove(topic.topicId)
        topics.topicsSuspected(setOf(topic.topicId))
        assertEquals(emptySet(), goneAfter(topics))
        assertTrue(topic.topicId in server.topics.getValue(EMAIL))
    }

    @Test
    fun `a send the server answers unknown_topic registers its topic again for the next`() = runTest {
        val (_, topics) = backgroundScope.signedUp()
        val topic = topics.add("backups")
        server.topics.getValue(EMAIL).remove(topic.topicId)
        val refused = assertFailsWith<ServerRefusal> { topics.send(topic.topicId, null, "hello", priority = 3, ttlSeconds = 3600) }
        assertEquals(ErrorCode.UNKNOWN_TOPIC, refused.code)
        assertEquals(emptySet(), goneAfter(topics))
        topics.send(topic.topicId, null, "hello again", priority = 3, ttlSeconds = 3600)
    }

    @Test
    fun `a topic not in the vault costs no vault fetch`() = runTest {
        val (_, topics) = backgroundScope.signedUp()
        val reads = server.vaultReads
        topics.topicsSuspected(setOf("deleted-here"))
        assertEquals(emptySet(), goneAfter(topics))
        assertEquals(reads, server.vaultReads)
    }

    @Test
    fun `a webhook topic the server lacks is registered again and never named gone`() = runTest {
        val (_, topics) = backgroundScope.signedUp()
        val topic = topics.add("front-door", webhook = true)
        server.topics.getValue(EMAIL).clear()
        server.hooks.clear()
        topics.topicsSuspected(setOf(topic.topicId))
        assertEquals(emptySet(), goneAfter(topics))
        assertEquals(topic.webhookToken, server.hooks.getValue(topic.topicId))
    }

    @Test
    fun `a topic deleted elsewhere is never registered again when the vault fetch fails`() = runTest {
        val (_, topics) = backgroundScope.signedUp()
        val topic = topics.add("backups")
        backgroundScope.otherDevice().delete(topic.topicId)
        server.whileVaultRead = { throw IOException("connection refused") }
        topics.topicsSuspected(setOf(topic.topicId))
        assertEquals(emptySet(), goneAfter(topics))
        assertEquals(emptySet(), server.topics.getValue(EMAIL))
    }

    @Test
    fun `a lock forgets what was gone`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        val topic = topics.add("backups")
        server.topics.getValue(EMAIL).remove(topic.topicId)
        server.topicCap = 0
        topics.refresh()
        assertEquals(setOf(topic.topicId), goneAfter(topics))
        session.lock()
        assertEquals(emptySet(), goneAfter(topics))
    }

    @Test
    fun `the inbox shown lists the topics only when nothing has since the account opened`() = runTest {
        val (_, topics) = backgroundScope.signedUp()
        // Nothing listed yet since the account opened: the first ask lists; a second doesn't; one after a start-over always does.
        // The listings run on the engine's thread, so each is waited for.
        topics.checkTopics(always = false)
        assertEquals(1, listings(atLeast = 1))
        topics.checkTopics(always = false)
        assertEquals(1, listings(atLeast = 1))
        topics.checkTopics(always = true)
        assertEquals(2, listings(atLeast = 2))
    }

    /** Waits for the listings of the server's topics to reach [atLeast], then a moment more, so one too many shows. */
    private suspend fun listings(atLeast: Int): Int = withContext(Dispatchers.Default) {
        withTimeoutOrNull(5.seconds) { while (server.topicsListed < atLeast) delay(5.milliseconds) }
        delay(100.milliseconds)
        server.topicsListed
    }
}
