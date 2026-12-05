package dev.whsp.client

import dev.whsp.core.AccountMeResponse
import dev.whsp.core.DevicePairPollResponse
import dev.whsp.core.DevicePairStartRequest
import dev.whsp.core.DevicePairStartResponse
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.PutVaultRequest
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.http.HttpStatusCode

/**
 * The account, vault and pairing routes (docs/PROTOCOL.md §4 and §5), each signed in with the account's bearer token. The vault
 * goes both ways encrypted: opening it is the caller's, with `core`. Refusals and failures as [RelayClient]'s.
 */
class AccountClient(http: HttpClient, server: ServerUrl) {
    private val api = Api(http, server)

    suspend fun startPairing(request: DevicePairStartRequest): DevicePairStartResponse = api.decode(
        api.send { post(api.url("/v1/auth/device/start")) { json(whspJson.encodeToString(request)) } },
    )

    suspend fun pollPairing(pairingId: String, userCode: String): DevicePairPollResponse = api.decode(
        api.send {
            get(api.url("/v1/auth/device/poll")) {
                timed()
                parameter("pairing_id", pairingId)
                parameter("code", userCode)
            }
        },
    )

    /** The account [token] signs in; `401 invalid_token` once it's revoked. */
    suspend fun me(token: String): AccountMeResponse = api.decode(api.send { get(api.url("/v1/auth/me")) { bearer(token) } })

    /** Revokes [token] on the server. */
    suspend fun logout(token: String) = api.check(api.send { post(api.url("/v1/auth/logout")) { bearer(token) } })

    suspend fun vault(token: String): EncryptedVaultRecord = api.decode(api.send { get(api.url("/v1/account/vault")) { bearer(token) } })

    /** Writes the vault if it is still at `expected_revision`; `409 vault_conflict` when someone else wrote first. */
    suspend fun putVault(token: String, request: PutVaultRequest): EncryptedVaultRecord = api.decode(
        api.send {
            put(api.url("/v1/account/vault")) {
                bearer(token)
                json(whspJson.encodeToString(request))
            }
        },
    )

    /** Registers a new topic id to the account, so the relay carries it; registering one the account holds again is fine. */
    suspend fun registerTopic(token: String, topicId: String) = api.check(api.send { put(api.url("/v1/account/topics/$topicId")) { bearer(token) } })

    /** Unregisters a topic, deleting its stored messages; false when the account didn't hold it. */
    suspend fun unregisterTopic(token: String, topicId: String): Boolean {
        val answer = api.send { delete(api.url("/v1/account/topics/$topicId")) { bearer(token) } }
        if (answer.status == HttpStatusCode.NotFound) return false
        api.check(answer)
        return true
    }
}
