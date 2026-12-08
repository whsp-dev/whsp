package dev.whsp.data

import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.client.TopicNameProblem
import dev.whsp.client.Unreachable
import dev.whsp.client.VaultKeptChanging
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspCrypto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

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
        return session to AccountTopics(session, server.client, server.relay)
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
        topics.send(topic.topicId, title = "Nightly", body = "Hello from backups", priority = 4)
        val (topicId, envelope) = server.published.single()
        assertEquals(topic.topicId, topicId)
        assertEquals(4, envelope.priority)
        assertFalse(envelope.ciphertext.contains("Hello"))
        val opened = WhspCrypto.open(topic.privateKey, topic.topicId, envelope.ciphertext)
        assertEquals("Nightly", opened.title)
        assertEquals("Hello from backups", opened.body)
        assertEquals(4, opened.priority)
    }

    @Test
    fun `a webhook topic is registered with its key and saved with its token`() = runTest {
        server.allowWebhooks = true
        val (session, topics) = backgroundScope.signedUp()
        assertTrue(topics.allowsWebhooks())
        val topic = topics.add("front-door", webhook = true)
        assertTrue(topic.isWebhook)
        assertEquals(server.hooks.getValue(topic.topicId), topic.webhookToken)
        assertEquals(listOf(topic), session.saved())
        assertEquals("http://whsp.test/v1/hook/" + topic.webhookToken, topics.webhookUrl(checkNotNull(topic.webhookToken)))
    }

    @Test
    fun `a server that makes no webhook topics refuses one and nothing is saved`() = runTest {
        val (session, topics) = backgroundScope.signedUp()
        assertFalse(topics.allowsWebhooks())
        assertEquals(ErrorCode.WEBHOOKS_DISABLED, assertFailsWith<ServerRefusal> { topics.add("front-door", webhook = true) }.code)
        assertEquals(emptyList(), session.saved())
    }

    @Test
    fun `a new url is kept in the vault for every device and the old one stops`() = runTest {
        server.allowWebhooks = true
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
        server.allowWebhooks = true
        val (_, topics) = backgroundScope.signedUp()
        val topic = topics.add("front-door", webhook = true)
        topics.send(topic.topicId, title = null, body = "Opened", priority = 4)
        assertEquals(emptyList(), server.published)
        assertEquals(topic.topicId to """{"body":"Opened","priority":4}""", server.hooked.single())
    }

    @Test
    fun `a test to a url replaced on another device is refused and the new url is fetched`() = runTest {
        server.allowWebhooks = true
        val (session, topics) = backgroundScope.signedUp()
        val topic = topics.add("front-door", webhook = true)
        val other = AccountSession(server.client, MemorySecretStore(), MemoryPreferences(), backgroundScope, iterations = ROUNDS)
        other.state.first { it != SessionState.Starting }
        other.signIn(EMAIL, "correct horse battery staple")
        AccountTopics(other, server.client, server.relay).newWebhookUrl(topic.topicId)

        val refused = assertFailsWith<ServerRefusal> { topics.send(topic.topicId, title = null, body = "Opened", priority = 3) }
        assertEquals(ErrorCode.UNKNOWN_TOPIC, refused.code)
        assertEquals(server.hooks.getValue(topic.topicId), session.topics().single().webhookToken)
    }
}
