package dev.whsp.client

import dev.whsp.core.AuthSessionResponse
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayMessage
import dev.whsp.core.SignupRequest
import dev.whsp.core.TopicVault
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspCrypto
import dev.whsp.server.Clock
import dev.whsp.server.ServerConfig
import dev.whsp.server.WhspDatabase
import dev.whsp.server.WhspServices
import dev.whsp.server.whspModule
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import io.ktor.server.cio.CIO
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import kotlinx.coroutines.runBlocking
import kotlin.test.assertEquals

/** PBKDF2 rounds for test accounts: the real 600,000 would make every sign-up take seconds. */
private const val TEST_ITERATIONS = 1_000

/** How long a test waits for something on a live connection. */
const val WAIT_MS = 10_000L

/**
 * A whsp server running in process on a local port, its [services] at hand, and the client's calls to it over the HTTP client the CLI
 * and the app use.
 */
class TestRelay(val http: HttpClient, val server: ServerUrl, val services: WhspServices) {
    val relay = RelayClient(http, server)
    val account = AccountClient(http, server)
    private var accounts = 0
    private val vaultKeys = mutableMapOf<String, ByteArray>()

    /** The `vault_data_key` the account of [token] was signed up with: only the client holds it. */
    fun vaultKey(token: String): ByteArray = vaultKeys.getValue(token)

    /** A new account's bearer token, signed up as the web app does it, with an empty vault. */
    suspend fun signUp(): String {
        val email = "user${++accounts}@example.com"
        val vaultDataKey = WhspAccountCrypto.generateVaultDataKey()
        val keys = WhspAccountCrypto.deriveMasterKeys(email, "correct horse battery", TEST_ITERATIONS)
        val recovery = WhspAccountCrypto.deriveRecoveryKeys(WhspAccountCrypto.generateRecoveryKey())
        val request = SignupRequest(
            email = email,
            authKey = keys.authKey,
            recoveryAuthKey = recovery.recoveryAuthKey,
            encryptedVault = WhspAccountCrypto.encryptVault(vaultDataKey, TopicVault(updatedAtMs = 1)),
            passwordWrappedKey = WhspAccountCrypto.wrapVaultDataKey(keys.passwordUnlockKey, vaultDataKey, "password"),
            recoveryWrappedKey = WhspAccountCrypto.wrapVaultDataKey(recovery.recoveryUnlockKey, vaultDataKey, "recovery"),
        )
        val answer = http.post(server.http + "/v1/auth/signup") {
            setBody(TextContent(whspJson.encodeToString(request), ContentType.Application.Json))
        }
        assertEquals(201, answer.status.value, answer.bodyAsText())
        return whspJson.decodeFromString<AuthSessionResponse>(answer.bodyAsText()).token.also { vaultKeys[it] = vaultDataKey }
    }

    /** A new topic registered to the account of [token]; its keys don't matter here, as the client never opens a message. */
    suspend fun topic(token: String): String = WhspCrypto.generateTopicKeyPair().topicId.also { account.registerTopic(token, it) }

    /** Publishes [ciphertext] as it is: the server can't tell it from a sealed box, and the client only moves it. */
    suspend fun publish(topicId: String, ciphertext: String, priority: Int = 3): RelayMessage =
        relay.publish(topicId, PublishEnvelope(ciphertext = ciphertext, priority = priority))
}

/**
 * Runs [block] against a fresh whsp server on a local port, over an in-memory database, with [whspHttpClient]. A real server, not
 * Ktor's test engine: that has no WebSockets on Kotlin/Native.
 */
fun withRelay(clock: Clock = Clock.System, config: ServerConfig = ServerConfig(), block: suspend (TestRelay) -> Unit) = runBlocking {
    val database = WhspDatabase.inMemory()
    val services = WhspServices(config, database, clock)
    val engine = embeddedServer(
        CIO,
        configure = {
            // A free port, picked by the system.
            connector {
                host = "127.0.0.1"
                port = 0
            }
        },
    ) { whspModule(services) }
    val http = whspHttpClient(TEST_CLIENT)
    try {
        engine.startSuspend(wait = false)
        val port = engine.engine.resolvedConnectors().first().port
        block(TestRelay(http, ServerUrl.parse("http://127.0.0.1:$port"), services))
    } finally {
        http.close()
        engine.stopSuspend(gracePeriodMillis = 0, timeoutMillis = 1000)
        database.close()
    }
}
