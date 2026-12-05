package dev.whsp.client

import dev.whsp.core.AccountMeResponse
import dev.whsp.core.DevicePairPollResponse
import dev.whsp.core.DevicePairStartRequest
import dev.whsp.core.DevicePairStartResponse
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.LiveSubscribeFrame
import dev.whsp.core.MessagePage
import dev.whsp.core.PutVaultRequest
import dev.whsp.core.SyncPage
import dev.whsp.core.SyncedEvent
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.http.HttpStatusCode
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flow

/**
 * The account, vault and pairing routes (docs/PROTOCOL.md §4 and §5), and the account's sync, history and socket (§3), each signed
 * in with the account's bearer token. The vault and the messages go both ways encrypted: opening them is the caller's, with `core`.
 * Refusals and failures as [RelayClient]'s.
 */
class AccountClient(private val http: HttpClient, private val server: ServerUrl) {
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

    /**
     * The account's changes after [since], a page at a time (`GET /v1/account/sync`, docs/PROTOCOL.md §3, Sync): each page is
     * emitted once it's read, and the next one is asked for from its cursor while `more` is true. Apply a page's changes in order,
     * then save its cursor. [limit] is the page size (the server's own when null). A cursor the server can't serve is refused with
     * `410` [ErrorCode.CURSOR_EXPIRED]: drop what's held and start over from `0`. A change of a `type` this client doesn't know is
     * left out of its page.
     */
    fun sync(token: String, since: Long, limit: Int? = null): Flow<SyncPage> = flow {
        var cursor = since
        do {
            val answer = api.send {
                get(api.url("/v1/account/sync")) {
                    bearer(token)
                    parameter("since", cursor)
                    limit?.let { parameter("limit", it) }
                }
            }
            val page = api.decode(answer, ::decodeSyncPage)
            if (page.more && page.cursor <= cursor) throw api.notWhsp("a page that doesn't move the cursor")
            emit(page)
            cursor = page.cursor
        } while (page.more)
    }

    /**
     * One page of the account's stored messages, newest first (`GET /v1/account/messages`, docs/PROTOCOL.md §3, History): those
     * numbered below [before] (the newest when null), at most [limit] (the server's own when null), of [topic] alone and of
     * [minPriority] and above when given. The next older page is asked for with [before] set to the last message's `seq`, while
     * `more` is true. The page's cursor is the account's newest change: [sync] and [follow] carry on from it.
     */
    suspend fun history(token: String, before: Long? = null, limit: Int? = null, topic: String? = null, minPriority: Int? = null): MessagePage = api.decode(
        api.send {
            get(api.url("/v1/account/messages")) {
                bearer(token)
                before?.let { parameter("before", it) }
                limit?.let { parameter("limit", it) }
                topic?.let { parameter("topic", it) }
                minPriority?.let { parameter("min_priority", it) }
            }
        },
    )

    /**
     * Follows the whole account on one connection (`WS /v1/account/ws` with `since`, docs/PROTOCOL.md §3, Sync): the changes after
     * [since] as [sync] would page them, then a [SyncedEvent] that ends the replay, then every change as it happens, topics the
     * account registers later included. Each [AccountEvent] carries its cursor; between the replay and the live changes nothing is
     * missed or sent twice. One frame is read for each one collected, and the connection closes when the collector stops.
     *
     * It ends when the server drops the connection (`1013 server_busy` included): reconnect from the cursor of the last change
     * applied. A refusal throws: [ErrorCode.INVALID_TOKEN] (signed out: drop what's held, don't reconnect), [ErrorCode.CURSOR_EXPIRED]
     * (start over from `0`).
     */
    fun follow(token: String, since: Long): Flow<AccountEvent> = channelFlow {
        val events = this
        var refused: CloseReason? = null
        api.call {
            http.webSocket(server.ws + "/v1/account/ws") {
                send(Frame.Text(whspJson.encodeToString(LiveSubscribeFrame(token = token, since = since))))
                for (frame in incoming) {
                    if (frame is Frame.Text) AccountEvent.of(frame.readText())?.let { events.send(it) }
                }
                refused = closeReason.await()?.takeIf { it.knownReason == CloseReason.Codes.VIOLATED_POLICY }
            }
        }
        refused?.let { throw socketRefusal(it.message) }
    }.buffer(Channel.RENDEZVOUS)
}
