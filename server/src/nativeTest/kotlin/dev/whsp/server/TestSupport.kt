package dev.whsp.server

import dev.whsp.core.AuthSessionResponse
import dev.whsp.core.RelayError
import dev.whsp.core.SignupRequest
import dev.whsp.core.TopicKeyPair
import dev.whsp.core.TopicVault
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspCrypto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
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
import kotlin.test.assertEquals

class MutableClock(var now: Long = 1_800_000_000_000L) : Clock {
    override fun nowMs(): Long = now
}

/** Runs [block] against a fresh server over its own in-memory database, closed afterwards. */
fun withServer(
    config: ServerConfig = ServerConfig(),
    clock: Clock = Clock.System,
    captcha: CaptchaVerifier? = null,
    block: suspend ApplicationTestBuilder.(services: WhspServices, client: HttpClient) -> Unit,
) {
    val database = WhspDatabase.inMemory()
    try {
        val services = WhspServices(config, database, clock, captcha)
        testApplication {
            application { whspModule(services) }
            val client = createClient { install(ContentNegotiation) { json(whspJson) } }
            block(services, client)
        }
    } finally {
        database.close()
    }
}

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

/** Registers [topicId] to an account made here, for tests that drive the store without HTTP. */
suspend fun RelayStore.registerForTest(database: WhspDatabase, topicId: String, accountId: String = "acct-test") {
    if (database.q.accountById(accountId).executeAsOneOrNull() == null) {
        database.q.insertAccount(accountId, "$accountId@example.com", ByteArray(16), ByteArray(32), ByteArray(16), ByteArray(32), 0)
    }
    register(accountId, topicId)
}
