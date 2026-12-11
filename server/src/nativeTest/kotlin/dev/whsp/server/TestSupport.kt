package dev.whsp.server

import app.cash.sqldelight.db.QueryResult
import dev.whsp.core.AuthSessionResponse
import dev.whsp.core.LiveEvent
import dev.whsp.core.LoginRequest
import dev.whsp.core.NotificationPayload
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RecoveryChallengeRequest
import dev.whsp.core.RecoveryChallengeResponse
import dev.whsp.core.RecoveryCompleteRequest
import dev.whsp.core.RelayError
import dev.whsp.core.RelayMessage
import dev.whsp.core.SignupRequest
import dev.whsp.core.TopicKeyPair
import dev.whsp.core.TopicVault
import dev.whsp.core.WebPushKeys
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspCrypto
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.EC
import dev.whyoleg.cryptography.algorithms.ECDH
import dev.whyoleg.cryptography.random.CryptographyRandom
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.test.assertEquals
import kotlin.test.assertIs

class MutableClock(var now: Long = 1_800_000_000_000L) : Clock {
    override fun nowMs(): Long = now
}

/**
 * Runs [block] against a fresh server over its own in-memory database, closed afterwards. Wake-ups go to [pushSender]; without one, to
 * the real web push sender (no test registers a browser without one) and to no FCM.
 */
fun withServer(
    config: ServerConfig = ServerConfig(),
    clock: Clock = Clock.System,
    captcha: CaptchaVerifier? = null,
    pushSender: PushSender? = null,
    pushTiming: PushTiming = PushTiming(),
    block: suspend ApplicationTestBuilder.(services: WhspServices, client: HttpClient) -> Unit,
) {
    val database = WhspDatabase.inMemory()
    try {
        val services = WhspServices(config, database, clock, captcha, pushSender, pushTiming)
        testApplication {
            application { whspModule(services) }
            val client = createClient { install(ContentNegotiation) { json(whspJson) } }
            block(services, client)
        }
    } finally {
        database.close()
    }
}

/**
 * Runs [block] against a real server on a free local port, for what Ktor's test engine can't do on Kotlin/Native: WebSockets. The
 * client sends relative paths to it; [wsUrl] is its `ws://` base. The reaper doesn't run: a test calls `services.reap()`.
 */
fun withLiveServer(
    config: ServerConfig = ServerConfig(),
    clock: Clock = Clock.System,
    block: suspend (services: WhspServices, client: HttpClient, wsUrl: String) -> Unit,
) = runBlocking {
    val database = WhspDatabase.inMemory()
    val services = WhspServices(config.copy(host = "127.0.0.1", port = 0), database, clock)
    val server = whspServer(services)
    try {
        server.startSuspend(wait = false)
        val port = server.engine.resolvedConnectors().first().port
        val client = HttpClient {
            install(ContentNegotiation) { json(whspJson) }
            install(WebSockets)
            defaultRequest { url("http://127.0.0.1:$port/") }
        }
        try {
            block(services, client, "ws://127.0.0.1:$port")
        } finally {
            client.close()
        }
    } finally {
        server.stopSuspend(gracePeriodMillis = 0, timeoutMillis = 1000)
        database.close()
    }
}

/** How long a test waits for a frame or a close on a live connection. */
const val WAIT_MS = 5_000L

/** The next live event on this connection. */
suspend fun DefaultClientWebSocketSession.nextEvent(): LiveEvent = withTimeout(WAIT_MS) {
    val frame = incoming.receive()
    assertIs<Frame.Text>(frame, "expected a text frame")
    whspJson.decodeFromString(LiveEvent.serializer(), frame.readText())
}

/** Publishes [body] sealed to [owned]'s key. */
suspend fun HttpClient.publish(owned: OwnedTopic, body: String): RelayMessage = post("/v1/topics/${owned.topicId}") {
    json()
    setBody(PublishEnvelope(ciphertext = WhspCrypto.seal(owned.keys.publicKey, NotificationPayload(body = body))))
}.body()

/** The repository's root, where settings.gradle.kts is: tests read the docs and the schema's files from it. */
val projectRoot: Path by lazy {
    generateSequence(SystemFileSystem.resolve(Path("."))) { it.parent }
        .firstOrNull { SystemFileSystem.exists(Path(it, "settings.gradle.kts")) }
        ?: error("Could not find the project root")
}

/** Runs [block] with a fresh folder in the system's temp directory, deleted afterwards even when it fails. */
fun <T> withTempDir(prefix: String, block: (Path) -> T): T {
    val dir = Path(SystemTemporaryDirectory, prefix + ServerCrypto.randomId(8))
    SystemFileSystem.createDirectories(dir)
    try {
        return block(dir)
    } finally {
        deleteRecursively(dir)
    }
}

fun deleteRecursively(path: Path) {
    if (SystemFileSystem.metadataOrNull(path)?.isDirectory == true) SystemFileSystem.list(path).forEach(::deleteRecursively)
    SystemFileSystem.delete(path, mustExist = false)
}

/** Runs [sql] with [args] bound in order, giving each row's first [columns] columns as text. */
fun WhspDatabase.query(sql: String, vararg args: String, columns: Int = 1): List<List<String?>> = driver.executeQuery(
    identifier = null,
    sql = sql,
    mapper = { cursor ->
        val rows = mutableListOf<List<String?>>()
        while (cursor.next().value) rows += List(columns) { cursor.getString(it) }
        QueryResult.Value(rows)
    },
    parameters = args.size,
) { args.forEachIndexed { i, arg -> bindString(i, arg) } }.value

fun HttpRequestBuilder.json() = contentType(ContentType.Application.Json)

fun HttpRequestBuilder.bearer(token: String) = header(HttpHeaders.Authorization, "Bearer $token")

/** Asserts this response is a refusal with [status] and the stable error [code]. */
suspend fun HttpResponse.assertError(status: HttpStatusCode, code: String) {
    assertEquals(status, this.status, bodyAsText())
    assertEquals(code, body<RelayError>().error)
}

/** A client-built sign-up (fast PBKDF2 for tests) plus the secrets only the client keeps. */
class TestAccount(val request: SignupRequest, val password: String, val recoveryKey: String, val vaultDataKey: ByteArray)

const val TEST_ITERATIONS = 1_000

suspend fun testAccount(email: String = "Alice@Example.com", password: String = "correct horse battery"): TestAccount {
    val keys = WhspAccountCrypto.deriveMasterKeys(email, password, TEST_ITERATIONS)
    val vaultDataKey = WhspAccountCrypto.generateVaultDataKey()
    val recoveryKey = WhspAccountCrypto.generateRecoveryKey()
    val rec = WhspAccountCrypto.deriveRecoveryKeys(recoveryKey)
    val request = SignupRequest(
        email = email,
        authKey = keys.authKey,
        recoveryAuthKey = rec.recoveryAuthKey,
        encryptedVault = WhspAccountCrypto.encryptVault(vaultDataKey, TopicVault(updatedAtMs = 1)),
        passwordWrappedKey = WhspAccountCrypto.wrapVaultDataKey(keys.passwordUnlockKey, vaultDataKey, "password"),
        recoveryWrappedKey = WhspAccountCrypto.wrapVaultDataKey(rec.recoveryUnlockKey, vaultDataKey, "recovery"),
    )
    return TestAccount(request, password, recoveryKey, vaultDataKey)
}

/** A topic an account registered, as the relay carries only those: the account's token and the topic's keys. */
class OwnedTopic(val token: String, val keys: TopicKeyPair) {
    val topicId: String get() = keys.topicId
}

/** Signs up an account (with [email]) and registers a new topic to it. */
suspend fun HttpClient.ownedTopic(email: String = "owner@example.com"): OwnedTopic {
    val session = post("/v1/auth/signup") {
        json()
        setBody(testAccount(email).request)
    }.body<AuthSessionResponse>()
    val keys = WhspCrypto.generateTopicKeyPair()
    val registered = put("/v1/account/topics/${keys.topicId}") { bearer(session.token) }
    assertEquals(HttpStatusCode.Created, registered.status, registered.bodyAsText())
    return OwnedTopic(session.token, keys)
}

/** Registers a new topic to the account of [token]. */
suspend fun HttpClient.registerAnother(token: String): OwnedTopic {
    val keys = WhspCrypto.generateTopicKeyPair()
    val registered = put("/v1/account/topics/${keys.topicId}") { bearer(token) }
    assertEquals(HttpStatusCode.Created, registered.status, registered.bodyAsText())
    return OwnedTopic(token, keys)
}

/** Registers [topicId] to an account made here, for tests that drive the store without HTTP. */
suspend fun RelayStore.registerForTest(database: WhspDatabase, topicId: String, accountId: String = "acct-test") {
    if (database.q.accountById(accountId).executeAsOneOrNull() == null) {
        database.q.insertAccount(accountId, "$accountId@example.com", ByteArray(16), ByteArray(32), ByteArray(16), ByteArray(32), 0)
    }
    register(accountId, topicId)
}

/** Another session for [account], as a second browser would get. */
suspend fun HttpClient.logIn(account: TestAccount): String {
    val keys = WhspAccountCrypto.deriveMasterKeys(account.request.email, account.password, TEST_ITERATIONS)
    return post("/v1/auth/login") {
        json()
        setBody(LoginRequest(account.request.email, keys.authKey))
    }.body<AuthSessionResponse>().token
}

/** Recovers [account] with its recovery key, which revokes every session it has; gives the new session's token. */
suspend fun HttpClient.recover(account: TestAccount): String {
    val complete = recoverResponse(account)
    assertEquals(HttpStatusCode.OK, complete.status)
    return complete.body<AuthSessionResponse>().token
}

/** [recover]'s last answer, `POST /v1/auth/recover/complete`'s, unchecked. */
suspend fun HttpClient.recoverResponse(account: TestAccount): HttpResponse {
    val email = account.request.email
    val rec = WhspAccountCrypto.deriveRecoveryKeys(account.recoveryKey)
    val vault = post("/v1/auth/recover/challenge") {
        json()
        setBody(RecoveryChallengeRequest(email, rec.recoveryAuthKey))
    }.body<RecoveryChallengeResponse>().vault
    val vaultDataKey = WhspAccountCrypto.unwrapVaultDataKey(rec.recoveryUnlockKey, vault.recoveryWrappedKey, "recovery")
    val newKeys = WhspAccountCrypto.deriveMasterKeys(email, "a new password", TEST_ITERATIONS)
    val newRec = WhspAccountCrypto.deriveRecoveryKeys(WhspAccountCrypto.generateRecoveryKey())
    return post("/v1/auth/recover/complete") {
        json()
        setBody(
            RecoveryCompleteRequest(
                email = email,
                recoveryAuthKey = rec.recoveryAuthKey,
                newAuthKey = newKeys.authKey,
                newRecoveryAuthKey = newRec.recoveryAuthKey,
                encryptedVault = vault.encryptedVault,
                newPasswordWrappedKey = WhspAccountCrypto.wrapVaultDataKey(newKeys.passwordUnlockKey, vaultDataKey, "password"),
                newRecoveryWrappedKey = WhspAccountCrypto.wrapVaultDataKey(newRec.recoveryUnlockKey, vaultDataKey, "recovery"),
            ),
        )
    }
}

/** The keys of a browser's push subscription, as a browser makes them: a fresh P-256 public key and a 16-byte secret. */
fun browserKeys(): WebPushKeys {
    val pair = CryptographyProvider.Default.get(ECDH).keyPairGenerator(EC.Curve.P256).generateKeyBlocking()
    return WebPushKeys(base64Url.encode(pair.publicKey.encodeToByteArrayBlocking(EC.PublicKey.Format.RAW)), base64Url.encode(CryptographyRandom.nextBytes(16)))
}
