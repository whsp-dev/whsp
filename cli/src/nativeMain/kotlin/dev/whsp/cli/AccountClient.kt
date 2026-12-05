package dev.whsp.cli

import dev.whsp.core.AccountMeResponse
import dev.whsp.core.DevicePairPollResponse
import dev.whsp.core.DevicePairStartRequest
import dev.whsp.core.DevicePairStartResponse
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.PutVaultRequest
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent

/** The account, vault and pairing routes the CLI uses (docs/PROTOCOL.md §4 and §5). Refusals and failures as [RelayClient]'s. */
class AccountClient(http: HttpClient, private val server: ServerUrl) {
    private val api = Api(http, server)

    suspend fun startPairing(request: DevicePairStartRequest): DevicePairStartResponse = api.decode(
        api.send { post(url("/v1/auth/device/start")) { json(cliJson.encodeToString(request)) } },
    )

    suspend fun pollPairing(pairingId: String, userCode: String): DevicePairPollResponse = api.decode(
        api.send {
            get(url("/v1/auth/device/poll")) {
                timeout { requestTimeoutMillis = REQUEST_TIMEOUT_MS }
                parameter("pairing_id", pairingId)
                parameter("code", userCode)
            }
        },
    )

    /** The account [token] signs in; `401 invalid_token` once it's revoked. */
    suspend fun me(token: String): AccountMeResponse = api.decode(api.send { get(url("/v1/auth/me")) { bearer(token) } })

    /** Revokes [token] on the server. */
    suspend fun logout(token: String) = api.check(api.send { post(url("/v1/auth/logout")) { bearer(token) } })

    suspend fun vault(token: String): EncryptedVaultRecord = api.decode(api.send { get(url("/v1/account/vault")) { bearer(token) } })

    /** Writes the vault if it is still at `expected_revision`; `409 vault_conflict` when someone else wrote first. */
    suspend fun putVault(token: String, request: PutVaultRequest): EncryptedVaultRecord = api.decode(
        api.send {
            put(url("/v1/account/vault")) {
                bearer(token)
                json(cliJson.encodeToString(request))
            }
        },
    )

    /** Registers a new topic id to the account, so the relay carries it; registering one the account holds again is fine. */
    suspend fun registerTopic(token: String, topicId: String) = api.check(api.send { put(url("/v1/account/topics/$topicId")) { bearer(token) } })

    /** Unregisters a topic, deleting its stored messages; false when the account didn't hold it. */
    suspend fun unregisterTopic(token: String, topicId: String): Boolean {
        val answer = api.send { delete(url("/v1/account/topics/$topicId")) { bearer(token) } }
        if (answer.status == HttpStatusCode.NotFound) return false
        api.check(answer)
        return true
    }

    private fun url(path: String) = server.http + path

    private fun HttpRequestBuilder.bearer(token: String) {
        timeout { requestTimeoutMillis = REQUEST_TIMEOUT_MS }
        header(HttpHeaders.Authorization, "Bearer $token")
    }

    private fun HttpRequestBuilder.json(body: String) {
        timeout { requestTimeoutMillis = REQUEST_TIMEOUT_MS }
        setBody(TextContent(body, ContentType.Application.Json))
    }
}
