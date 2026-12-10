package dev.whsp.client

import dev.whsp.core.AccountDeviceList
import dev.whsp.core.AccountMeResponse
import dev.whsp.core.AccountStatus
import dev.whsp.core.AccountTopic
import dev.whsp.core.AccountTopicsResponse
import dev.whsp.core.AuthSessionResponse
import dev.whsp.core.DeleteAccountRequest
import dev.whsp.core.DevicePairPollResponse
import dev.whsp.core.DevicePairStartRequest
import dev.whsp.core.DevicePairStartResponse
import dev.whsp.core.DeviceRegistration
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.LiveSubscribeFrame
import dev.whsp.core.LoginRequest
import dev.whsp.core.MessagePage
import dev.whsp.core.PutVaultRequest
import dev.whsp.core.ServerPublicConfig
import dev.whsp.core.SignupRequest
import dev.whsp.core.SyncPage
import dev.whsp.core.SyncedEvent
import dev.whsp.core.TopicKind
import dev.whsp.core.TopicRegistration
import dev.whsp.core.WebhookTokenUpdate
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * The account, vault and pairing routes (docs/PROTOCOL.md §4 and §5), and the account's sync, history and socket (§3), each signed
 * in with the account's bearer token. The vault and the messages go both ways encrypted: opening them is the caller's, with `core`.
 * Refusals and failures as [RelayClient]'s.
 */
class AccountClient(private val http: HttpClient, private val server: ServerUrl) {
    private val api = Api(http, server)

    /** What the server allows (`GET /v1/config`): whether it takes sign-ups, and the Turnstile site key when it asks for a human check. */
    suspend fun config(): ServerPublicConfig = api.decode(api.send { get(api.url("/v1/config")) { timed() } })

    /**
     * Makes the account with its verifiers and its encrypted, empty vault (`POST /v1/auth/signup`), signed in: the keys are made by
     * the caller, with `core`, and never sent. Refused with `409` [ErrorCode.EMAIL_TAKEN], `403` [ErrorCode.SIGNUP_CLOSED] or
     * [ErrorCode.CAPTCHA_FAILED], `503` [ErrorCode.CAPTCHA_UNAVAILABLE].
     */
    suspend fun signUp(request: SignupRequest): AuthSessionResponse =
        api.decode(api.send { post(api.url("/v1/auth/signup")) { json(whspJson.encodeToString(request)) } })

    /** Signs in with the password's `auth_key` (`POST /v1/auth/login`); `401` [ErrorCode.INVALID_CREDENTIALS] when they don't match. */
    suspend fun logIn(request: LoginRequest): AuthSessionResponse =
        api.decode(api.send { post(api.url("/v1/auth/login")) { json(whspJson.encodeToString(request)) } })

    /**
     * Deletes the account of [token] and everything it holds (`DELETE /v1/account`), once [authKey], derived from the password
     * again, proves it's still the person's: `401` [ErrorCode.INVALID_CREDENTIALS] otherwise, and nothing changes.
     */
    suspend fun deleteAccount(token: String, authKey: String) = api.check(
        api.send {
            delete(api.url("/v1/account")) {
                bearer(token)
                json(whspJson.encodeToString(DeleteAccountRequest(authKey)))
            }
        },
    )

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

    /** The account's plan and the caps it gives (`GET /v1/account`, docs/PROTOCOL.md §6, Plans). */
    suspend fun account(token: String): AccountStatus = api.decode(api.send { get(api.url("/v1/account")) { bearer(token) } })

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

    /**
     * Registers a webhook topic (docs/PROTOCOL.md §1, §4) with [publicKey], its own `whsp_pub_` key, which the server seals its
     * messages with, and [webhookToken], made with [dev.whsp.core.WhspCrypto.newWebhookToken] and saved in the vault first, read
     * from the vault at [vaultRevision]: true when it's new, false when the account already held it so. Refused with `409`
     * [ErrorCode.VAULT_CONFLICT] when the vault has changed since (read it again and send what it holds),
     * [ErrorCode.WEBHOOK_TOKEN_DIFFERS] when the topic has another token ([setWebhookToken] changes it),
     * [ErrorCode.WEBHOOK_TOKEN_TAKEN] or [ErrorCode.WRONG_TOPIC_KIND].
     */
    suspend fun registerWebhookTopic(token: String, topicId: String, publicKey: String, webhookToken: String, vaultRevision: Long): Boolean {
        val answer = api.send {
            put(api.url("/v1/account/topics/$topicId")) {
                bearer(token)
                json(whspJson.encodeToString(TopicRegistration(TopicKind.WEBHOOK, publicKey, webhookToken, vaultRevision)))
            }
        }
        api.check(answer)
        return answer.status == HttpStatusCode.Created
    }

    /**
     * Makes [webhookToken], saved in the vault first and read from it at [vaultRevision], a webhook topic's token: the old URL stops
     * at once. Sending the token the topic has already changes nothing, so it's safe to send again. Refused with `409`
     * [ErrorCode.VAULT_CONFLICT], [ErrorCode.WEBHOOK_TOKEN_TAKEN] or [ErrorCode.WRONG_TOPIC_KIND], `404` [ErrorCode.UNKNOWN_TOPIC].
     */
    suspend fun setWebhookToken(token: String, topicId: String, webhookToken: String, vaultRevision: Long) = api.check(
        api.send {
            post(api.url("/v1/account/topics/$topicId/webhook-token")) {
                bearer(token)
                json(whspJson.encodeToString(WebhookTokenUpdate(webhookToken, vaultRevision)))
            }
        },
    )

    /**
     * Every topic the account registered, with its kind and, for a webhook topic, its token's hash: a client whose vault holds a
     * token with another hash ([dev.whsp.core.WhspCrypto.webhookTokenHash]), or a topic not listed, sends it again.
     */
    suspend fun topics(token: String): List<AccountTopic> =
        api.decode<AccountTopicsResponse>(api.send { get(api.url("/v1/account/topics")) { bearer(token) } }).topics

    /** A webhook topic's URL on this server, for its [webhookToken]: what a service posts to. */
    fun webhookUrl(webhookToken: String): String = api.url("/v1/hook/$webhookToken")

    /** Unregisters a topic, deleting its stored messages; false when the account didn't hold it. */
    suspend fun unregisterTopic(token: String, topicId: String): Boolean {
        val answer = api.send { delete(api.url("/v1/account/topics/$topicId")) { bearer(token) } }
        if (answer.status == HttpStatusCode.NotFound) return false
        api.check(answer)
        return true
    }

    /**
     * Registers this device for push wake-ups (`PUT /v1/account/devices/{deviceId}`, docs/PROTOCOL.md §4, Devices), or registers it
     * again with what [registration] says now (its push token, name and muted topics replace what it said before): true when it's
     * new. [deviceId] is the install's own, made once with [newDeviceId] and kept. Send it after signing in, on every new push token,
     * and on starting at most once a day. The device is tied to [token]'s session: signing out removes it. Refused with `400`
     * [ErrorCode.BAD_DEVICE] or [ErrorCode.BAD_TOPIC_ID], `403` [ErrorCode.DEVICE_LIMIT].
     */
    suspend fun registerDevice(token: String, deviceId: String, registration: DeviceRegistration): Boolean {
        val answer = api.send {
            put(api.url("/v1/account/devices/$deviceId")) {
                bearer(token)
                json(whspJson.encodeToString(registration))
            }
        }
        api.check(answer)
        return answer.status == HttpStatusCode.Created
    }

    /**
     * The account's devices, most recently active first, and the most it may register (`GET /v1/account/devices`, docs/PROTOCOL.md
     * §4, Devices). Each one's name is sealed: open it with [dev.whsp.core.WhspAccountCrypto.openDeviceName].
     */
    suspend fun devices(token: String): AccountDeviceList = api.decode(api.send { get(api.url("/v1/account/devices")) { bearer(token) } })

    /**
     * Removes a device of the account (`DELETE /v1/account/devices/{deviceId}`); false when the account had none by that id. Another
     * device is signed out too; this session's own device is only unregistered.
     */
    suspend fun removeDevice(token: String, deviceId: String): Boolean {
        val answer = api.send { delete(api.url("/v1/account/devices/$deviceId")) { bearer(token) } }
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
     * It ends when the server closes the connection (`1013 server_busy` included), and throws [Unreachable] when it drops: either
     * way, reconnect from the cursor of the last change applied. A refusal throws [ServerRefusal]: [ErrorCode.INVALID_TOKEN] (signed
     * out: drop what's held, don't reconnect), [ErrorCode.CURSOR_EXPIRED] (start over from `0`).
     *
     * The server refuses by closing the socket with the code as its reason, and an engine can lose that close frame: Darwin, when
     * the connection goes before it has read it. So whenever the connection ends without a refusal, the server is asked over HTTP
     * (one change of [sync], from the last cursor), which states a refusal reliably: a refusal never comes out as a mere drop.
     */
    fun follow(token: String, since: Long): Flow<AccountEvent> = channelFlow {
        val events = this
        var cursor = since
        var ending: CloseReason? = null
        try {
            api.call {
                http.webSocket(server.ws + "/v1/account/ws") {
                    socketLog.d { "account socket open, from cursor $since" }
                    send(Frame.Text(whspJson.encodeToString(LiveSubscribeFrame(token = token, since = since))))
                    for (frame in incoming) {
                        val event = (frame as? Frame.Text)?.let { AccountEvent.of(it.readText()) } ?: continue
                        events.send(event)
                        cursor = event.cursor
                    }
                    ending = closeReason.await()
                }
            }
        } catch (e: Unreachable) {
            socketLog.i(e) { "account socket dropped at cursor $cursor" }
            checkStillServed(token, cursor)
            throw e
        }
        val refusal = ending?.takeIf { it.knownReason == CloseReason.Codes.VIOLATED_POLICY }
        // The reason is the error code alone (docs/PROTOCOL.md §3): nothing the server was sent.
        socketLog.d { "account socket closed at cursor $cursor: ${ending?.code ?: "no close frame"} ${ending?.message.orEmpty()}" }
        if (refusal != null) throw socketRefusal(refusal.message, server)
        // Closed without a refusal: server_busy, going away, or a close frame the engine lost.
        checkStillServed(token, cursor)
        if (ending == null || ending?.code == NO_CLOSE_FRAME) throw Unreachable(server.http, CLOSED_WITHOUT_REASON)
    }.buffer(Channel.RENDEZVOUS)

    /** Throws the refusal the server gives [token] and [cursor] over HTTP, if it gives one: why a connection may have ended. */
    private suspend fun checkStillServed(token: String, cursor: Long) {
        sync(token, cursor, limit = 1).first()
    }

    companion object {
        /** `1006`, never sent on the wire: what Ktor reports for a connection that ended without a close frame. */
        private const val NO_CLOSE_FRAME: Short = 1006

        /** A new install's device id: random, 32 hex characters, made once and kept for as long as the app is installed. */
        @OptIn(ExperimentalUuidApi::class)
        fun newDeviceId(): String = Uuid.random().toHexString()
    }
}
