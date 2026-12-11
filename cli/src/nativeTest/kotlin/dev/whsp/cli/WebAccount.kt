package dev.whsp.cli

import dev.whsp.core.AuthSessionResponse
import dev.whsp.core.DeviceBundlePayload
import dev.whsp.core.DeviceMintTokenRequest
import dev.whsp.core.DeviceMintTokenResponse
import dev.whsp.core.DevicePairApproveRequest
import dev.whsp.core.DevicePairLookupResponse
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.PutVaultRequest
import dev.whsp.core.SignupRequest
import dev.whsp.core.TopicKeyPair
import dev.whsp.core.TopicVault
import dev.whsp.core.VaultTopic
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspCrypto
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** PBKDF2 rounds for test accounts: the real 600,000 would make every sign-up take seconds. */
const val TEST_ITERATIONS = 1_000

/**
 * The browser's side of an account, done with `core`'s crypto the way the web app does it: sign-up, the vault, and approving a
 * `whsp login` as `/app/pair` will.
 */
class WebAccount private constructor(
    private val http: HttpClient,
    private val server: String,
    val accountId: String,
    val email: String,
    val token: String,
    val vaultDataKey: ByteArray,
) {
    /** Approves the pairing behind the URL `whsp login` printed: checks its key, mints the CLI's token, seals the bundle to it. */
    suspend fun approve(url: String) {
        assertTrue(url.startsWith("$server/app/pair?code="), url)
        val code = url.substringAfter("code=").substringBefore('#')
        val cliPublicKey = url.substringAfter("#pub=").substringBefore('&')
        val lookup = http.get("$server/v1/auth/device/lookup") {
            bearer()
            parameter("code", code)
        }.decode<DevicePairLookupResponse>()
        assertEquals(cliPublicKey, lookup.cliPublicKey, "the key in the URL is the one the server holds")
        val minted = http.post("$server/v1/auth/device/mint-token") {
            bearer()
            json(cliJson.encodeToString(DeviceMintTokenRequest(code)))
        }.decode<DeviceMintTokenResponse>()
        val bundle = DeviceBundlePayload(accountId, email, minted.cliSessionToken, WhspAccountCrypto.encodeKeyBase64Url(vaultDataKey))
        val sealed = WhspAccountCrypto.sealDeviceBundle(cliPublicKey, code, bundle)
        val approved = http.post("$server/v1/auth/device/approve") {
            bearer()
            json(cliJson.encodeToString(DevicePairApproveRequest(code, sealed)))
        }
        assertTrue(approved.status.isSuccess(), approved.bodyAsText())
    }

    suspend fun vault(): Pair<EncryptedVaultRecord, TopicVault> {
        val record = http.get("$server/v1/account/vault") { bearer() }.decode<EncryptedVaultRecord>()
        return record to WhspAccountCrypto.decryptVault(vaultDataKey, record.encryptedVault)
    }

    suspend fun vaultJson(): JsonObject {
        val record = http.get("$server/v1/account/vault") { bearer() }.decode<EncryptedVaultRecord>()
        return WhspAccountCrypto.decryptVaultJson(vaultDataKey, record.encryptedVault)
    }

    /** Writes [json] as the whole vault, the way a newer web app might, with fields the CLI doesn't know. */
    suspend fun putVaultJson(json: String) {
        val (record, _) = vault()
        val encrypted = WhspAccountCrypto.encryptVaultJson(vaultDataKey, Json.parseToJsonElement(json).jsonObject)
        http.put("$server/v1/account/vault") {
            bearer()
            json(cliJson.encodeToString(PutVaultRequest(expectedRevision = record.revision, encryptedVault = encrypted)))
        }.decode<EncryptedVaultRecord>()
    }

    /** Puts [encryptedVault] as the vault exactly as given, sealed by a client this test stands in for. */
    suspend fun putEncryptedVault(encryptedVault: String) {
        val record = http.get("$server/v1/account/vault") { bearer() }.decode<EncryptedVaultRecord>()
        http.put("$server/v1/account/vault") {
            bearer()
            json(cliJson.encodeToString(PutVaultRequest(expectedRevision = record.revision, encryptedVault = encryptedVault)))
        }.decode<EncryptedVaultRecord>()
    }

    /** The vault as the server holds it, still encrypted. */
    suspend fun encryptedVault(): EncryptedVaultRecord = http.get("$server/v1/account/vault") { bearer() }.decode<EncryptedVaultRecord>()

    /** Registers [topicId] to the account, as the web app does for each topic it makes. */
    suspend fun registerTopic(topicId: String) {
        val answer = http.put("$server/v1/account/topics/$topicId") { bearer() }
        assertTrue(answer.status.isSuccess(), answer.bodyAsText())
    }

    /** A topic registered to the account but kept in no vault: its keys, as 'whsp topics key' would hand them out. */
    suspend fun registeredKeys(): TopicKeyPair = WhspCrypto.generateTopicKeyPair().also { registerTopic(it.topicId) }

    /** Adds a topic from the browser, as another device writing the vault would. */
    suspend fun addTopic(name: String) {
        val (record, vault) = vault()
        val keys = WhspCrypto.generateTopicKeyPair()
        registerTopic(keys.topicId)
        val topic = VaultTopic(keys.topicId, name, publicKey = keys.publicKey, privateKey = keys.privateKey, createdAtMs = 1)
        val encrypted = WhspAccountCrypto.encryptVault(vaultDataKey, vault.copy(topics = vault.topics + topic))
        http.put("$server/v1/account/vault") {
            bearer()
            json(cliJson.encodeToString(PutVaultRequest(expectedRevision = record.revision, encryptedVault = encrypted)))
        }.decode<EncryptedVaultRecord>()
    }

    private fun HttpRequestBuilder.bearer() = header(HttpHeaders.Authorization, "Bearer $token")

    companion object {
        suspend fun signUp(
            http: HttpClient,
            server: String,
            email: String = "alice@example.com",
            password: String = "correct horse battery",
            vaultDataKey: ByteArray = WhspAccountCrypto.generateVaultDataKey(),
        ): WebAccount {
            val keys = WhspAccountCrypto.deriveMasterKeys(email, password, TEST_ITERATIONS)
            val recovery = WhspAccountCrypto.deriveRecoveryKeys(WhspAccountCrypto.generateRecoveryKey())
            val request = SignupRequest(
                email = email,
                authKey = keys.authKey,
                recoveryAuthKey = recovery.recoveryAuthKey,
                encryptedVault = WhspAccountCrypto.encryptVault(vaultDataKey, TopicVault(updatedAtMs = 1)),
                passwordWrappedKey = WhspAccountCrypto.wrapVaultDataKey(keys.passwordUnlockKey, vaultDataKey, "password"),
                recoveryWrappedKey = WhspAccountCrypto.wrapVaultDataKey(recovery.recoveryUnlockKey, vaultDataKey, "recovery"),
            )
            val session = http.post("$server/v1/auth/signup") { json(cliJson.encodeToString(request)) }.decode<AuthSessionResponse>()
            return WebAccount(http, server, session.accountId, session.email, session.token, vaultDataKey)
        }

        private fun HttpRequestBuilder.json(body: String) = setBody(TextContent(body, ContentType.Application.Json))

        private suspend inline fun <reified T> HttpResponse.decode(): T {
            val body = bodyAsText()
            assertTrue(status.isSuccess(), "HTTP ${status.value}: $body")
            return cliJson.decodeFromString<T>(body)
        }
    }
}
