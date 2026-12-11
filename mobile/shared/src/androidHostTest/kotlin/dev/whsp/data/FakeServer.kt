package dev.whsp.data

import dev.whsp.client.AccountClient
import dev.whsp.client.ErrorCode
import dev.whsp.client.RelayClient
import dev.whsp.client.ServerUrl
import dev.whsp.core.AccountDevice
import dev.whsp.core.AccountDeviceList
import dev.whsp.core.AccountPlan
import dev.whsp.core.AccountStatus
import dev.whsp.core.AccountTopic
import dev.whsp.core.AccountTopicsResponse
import dev.whsp.core.AuthSessionResponse
import dev.whsp.core.DeleteAccountRequest
import dev.whsp.core.DeviceRegistration
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.LoginRequest
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.PutVaultRequest
import dev.whsp.core.RelayError
import dev.whsp.core.RelayMessage
import dev.whsp.core.ServerPublicConfig
import dev.whsp.core.SignupRequest
import dev.whsp.core.TopicKind
import dev.whsp.core.TopicRegistration
import dev.whsp.core.WebhookReceipt
import dev.whsp.core.WebhookTokenUpdate
import dev.whsp.core.WhspCrypto
import dev.whsp.ui.theme.ThemeChoice
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import java.io.IOException

/**
 * The few routes the session uses, answered in memory as whsp-server answers them (docs/PROTOCOL.md): accounts by email, tokens
 * that work until logged out or [revokeAll]. It holds what the real server holds, ciphertext and `auth_key` alone. [unreachable]
 * drops every connection.
 */
class FakeServer(var allowSignup: Boolean = true, var siteKey: String? = null) {
    private val json = Json { ignoreUnknownKeys = true }
    private val accounts = mutableMapOf<String, SignupRequest>()
    private val tokens = mutableMapOf<String, String>()
    private var minted = 0

    var unreachable = false

    /** The vault `GET /v1/account/vault` gives, when set, in place of the account's: one the app can't open, say. */
    var vaultGiven: String? = null

    /** Tokens logged out or revoked: what the session gave up. */
    val revoked = mutableListOf<String>()

    /** Registered devices by id, each with the session that registered it; that session ending removes it. */
    val devices = MutableStateFlow<Map<String, Pair<String, DeviceRegistration>>>(emptyMap())

    /** The most devices an account may register, when set: one more is refused with `device_limit`, as the server does. */
    var deviceCap: Int? = null

    /** When each device was first registered and last registered again, by id: [nowMs] as each registration arrives. */
    private val deviceTimes = mutableMapOf<String, Pair<Long, Long>>()

    /** The server's clock for what it stamps on devices. */
    var nowMs: Long = UPDATED_AT_MS

    /**
     * Another device of [email]'s account, registered on a session of its own at [registeredAtMs] (first at [createdAtMs]) with
     * [sealedName]: a phone or browser signed in elsewhere. Its session's token, which removing it revokes.
     */
    fun addDevice(
        email: String,
        id: String,
        platform: String = DeviceRegistration.PLATFORM_ANDROID,
        sealedName: String? = null,
        createdAtMs: Long = nowMs,
        registeredAtMs: Long = createdAtMs,
    ): String {
        val token = "whsp_tok_${++minted}"
        tokens[token] = email
        devices.update { it + (id to (token to DeviceRegistration(platform, "push-$id", sealedName))) }
        deviceTimes[id] = createdAtMs to registeredAtMs
        return token
    }

    /** Every registration sent, in order. */
    val registrations = mutableListOf<DeviceRegistration>()

    /** Each account's vault as last saved, by email: only ciphertext, at its revision. */
    private val vaults = mutableMapOf<String, EncryptedVaultRecord>()

    /** Topic ids registered to the accounts, by email. */
    val topics = mutableMapOf<String, MutableSet<String>>()

    /** The most topics an account may register, when set: one more is refused with `topic_limit`. */
    var topicCap: Int? = null

    /**
     * How many of an account's topics take messages, when set, as a plan's cap does once the account is past it: the newer ones are
     * listed `disabled`, and a publish to one is refused with `topic_disabled`.
     */
    var topicTake: Int? = null

    /** The plan `GET /v1/account` gives, and when its period ends; its caps are [topicCap] (or 5) and 250 messages a day. */
    var plan: String = AccountPlan.FREE
    var planEndsAtMs: Long? = null
    var renews = false

    /** Whether `GET /v1/config` fails, as a server between restarts might. */
    var configFails = false

    /** Vault reads answered so far. */
    var vaultReads = 0

    /** Runs once a vault read has been read but before it's answered: a save landing while the answer is on its way, say. */
    var whileVaultRead: suspend (email: String) -> Unit = {}

    /** Runs as a vault save arrives, before it's checked: another device saving first, say. */
    var beforeVaultPut: (email: String) -> Unit = {}

    /** Runs once a vault save is kept: the session ending right after, say. */
    var afterVaultPut: (email: String) -> Unit = {}

    /** The vault of [email] as this server holds it, whatever the sessions. */
    fun vaultOf(email: String): EncryptedVaultRecord = vaults.getValue(email)

    /** Vault saves drop the connection while set; nothing is saved. */
    var vaultPutUnreachable = false

    /** Another device saves the vault of [email] as it is, so a save made with the revision before fails with `vault_conflict`. */
    fun saveElsewhere(email: String) {
        vaults[email] = vaults.getValue(email).let { it.copy(revision = it.revision + 1) }
    }

    private val http = HttpClient(MockEngine { request -> answer(request) }) { install(HttpTimeout) }

    val client = AccountClient(http, ServerUrl.parse("http://whsp.test"))

    /** The relay's routes on the same server, for what the app publishes. */
    val relay = RelayClient(http, ServerUrl.parse("http://whsp.test"))

    /** What was published, by topic id, as the relay received it: only ciphertext and a priority. */
    val published = mutableListOf<Pair<String, PublishEnvelope>>()

    /** Each webhook topic's current token, by topic id, as the app sent it: an old one stops when a new one is set. */
    val hooks = mutableMapOf<String, String>()

    /** Each webhook token the app sent, in order, by topic id, through either route: registering or setting it. */
    val hookSent = mutableListOf<Pair<String, String>>()

    /** How often `GET /v1/account/topics` was asked. */
    var topicsListed = 0

    /** Runs as a webhook token arrives, before it's checked: another device saving the vault first, say. */
    var beforeHookSent: (email: String) -> Unit = {}

    /** Refuses the next webhook tokens sent with `409` and this code while set (`webhook_token_taken`, say). */
    var hookRefusal: String? = null

    /** The status [hookRefusal] is sent with. */
    var hookRefusalStatus = HttpStatusCode.Conflict

    /** What was posted to webhook URLs, by topic id, as the JSON body arrived. */
    val hooked = mutableListOf<Pair<String, String>>()

    /** Ends every session, as a password reset elsewhere does. */
    fun revokeAll() {
        revoked += tokens.keys
        tokens.clear()
    }

    private suspend fun MockRequestHandleScope.answer(request: HttpRequestData): HttpResponseData {
        if (unreachable) throw IOException("connection refused")
        val path = request.url.encodedPath
        webhookRoute(path, request)?.let { return it }
        topicRoute(path, request)?.let { return it }
        return when {
            path == "/v1/config" -> config()
            path == "/v1/auth/signup" -> signUp(json.decodeFromString(SignupRequest.serializer(), request.text()))
            path == "/v1/auth/login" -> logIn(json.decodeFromString(LoginRequest.serializer(), request.text()))
            path == "/v1/auth/logout" -> withToken(request) { token ->
                tokens.remove(token)
                revoked += token
                devices.update { held -> held.filterValues { it.first != token } }
                respond("", HttpStatusCode.NoContent)
            }
            path == DEVICES.removeSuffix("/") && request.method == HttpMethod.Get -> withToken(request) { token -> listDevices(tokens.getValue(token)) }
            path.startsWith(DEVICES) && request.method == HttpMethod.Put -> register(request, path.removePrefix(DEVICES))
            path.startsWith(DEVICES) && request.method == HttpMethod.Delete -> withToken(request) { token -> removeDevice(token, path.removePrefix(DEVICES)) }
            path == "/v1/account/vault" && request.method == HttpMethod.Get -> withToken(request) { token ->
                val vault = vaults.getValue(tokens.getValue(token))
                whileVaultRead(tokens.getValue(token))
                vaultReads++
                ok(json.encodeToString(EncryptedVaultRecord.serializer(), vaultGiven?.let { vault.copy(encryptedVault = it) } ?: vault))
            }
            path == "/v1/account/vault" && request.method == HttpMethod.Put -> putVault(request)
            path.startsWith(TOPICS) && request.method == HttpMethod.Delete -> withToken(request) { token ->
                val removed = topics[tokens.getValue(token)]?.remove(path.removePrefix(TOPICS)) == true
                if (removed) respond("", HttpStatusCode.NoContent) else refuse(HttpStatusCode.NotFound, ErrorCode.UNKNOWN_TOPIC)
            }
            path == "/v1/account" && request.method == HttpMethod.Delete -> deleteAccount(request)
            path == "/v1/account" && request.method == HttpMethod.Get -> withToken(request) { token -> accountStatus(tokens.getValue(token)) }
            path.startsWith(RELAY) && request.method == HttpMethod.Post -> publish(path.removePrefix(RELAY), request)
            else -> refuse(HttpStatusCode.NotFound, ErrorCode.NOT_FOUND)
        }
    }

    private fun MockRequestHandleScope.signUp(request: SignupRequest): HttpResponseData {
        if (!allowSignup) return refuse(HttpStatusCode.Forbidden, ErrorCode.SIGNUP_CLOSED)
        if (request.email in accounts) return refuse(HttpStatusCode.Conflict, ErrorCode.EMAIL_TAKEN)
        accounts[request.email] = request
        vaults[request.email] = EncryptedVaultRecord(1, request.encryptedVault, request.passwordWrappedKey, request.recoveryWrappedKey, UPDATED_AT_MS)
        return session(request.email)
    }

    private suspend fun MockRequestHandleScope.publish(topicId: String, request: HttpRequestData): HttpResponseData {
        val take = topicTake
        if (take != null && topics.values.any { topicId in it.drop(take) }) return refuse(HttpStatusCode.Forbidden, ErrorCode.TOPIC_DISABLED, take)
        // As the server: a topic no account holds takes nothing.
        if (topics.values.none { topicId in it }) return refuse(HttpStatusCode.NotFound, ErrorCode.UNKNOWN_TOPIC)
        val envelope = json.decodeFromString(PublishEnvelope.serializer(), request.text())
        published += topicId to envelope
        val message = RelayMessage("m${published.size}", topicId, ciphertext = envelope.ciphertext, createdAtMs = UPDATED_AT_MS, priority = envelope.priority)
        return respond(json.encodeToString(RelayMessage.serializer(), message), HttpStatusCode.Created, headersOf(HttpHeaders.ContentType, "application/json"))
    }

    /** Saves the vault when `expected_revision` is the one held, as the server does; else `409 vault_conflict`. */
    private suspend fun MockRequestHandleScope.putVault(request: HttpRequestData): HttpResponseData {
        val body = json.decodeFromString(PutVaultRequest.serializer(), request.text())
        if (vaultPutUnreachable) throw IOException("connection reset")
        return withToken(request) { token ->
            val email = tokens.getValue(token)
            beforeVaultPut(email)
            val held = vaults.getValue(email)
            if (body.expectedRevision != held.revision) return@withToken refuse(HttpStatusCode.Conflict, ErrorCode.VAULT_CONFLICT)
            val saved = held.copy(revision = held.revision + 1, encryptedVault = body.encryptedVault)
            vaults[email] = saved
            afterVaultPut(email)
            ok(json.encodeToString(EncryptedVaultRecord.serializer(), saved))
        }
    }

    /** Listing and registering the account's topics; null for any other route. */
    private suspend fun MockRequestHandleScope.topicRoute(path: String, request: HttpRequestData): HttpResponseData? = when {
        path == TOPICS.removeSuffix("/") && request.method == HttpMethod.Get -> withToken(request) { token -> listTopics(token) }
        path.startsWith(TOPICS) && request.method == HttpMethod.Put -> {
            val registration = request.text().takeIf { it.isNotEmpty() }?.let { json.decodeFromString(TopicRegistration.serializer(), it) }
            withToken(request) { token -> registerTopic(token, path.removePrefix(TOPICS), registration?.takeIf { it.kind == TopicKind.WEBHOOK }) }
        }
        else -> null
    }

    /** Every topic the account holds, oldest first, each webhook topic with its token's hash, those past [topicTake] disabled. */
    private suspend fun MockRequestHandleScope.listTopics(token: String): HttpResponseData {
        topicsListed++
        val take = topicTake
        val listed = topics[tokens.getValue(token)].orEmpty().mapIndexed { i, id ->
            val hook = hooks[id]
            AccountTopic(
                id,
                if (hook == null) TopicKind.SEALED else TopicKind.WEBHOOK,
                hook?.let { WhspCrypto.webhookTokenHash(it) },
                disabled = take != null && i >= take,
            )
        }
        return ok(json.encodeToString(AccountTopicsResponse.serializer(), AccountTopicsResponse(listed)))
    }

    /** Registers topic [id]; a webhook one with the token in [webhook], checked as [checkHook] checks it. */
    private fun MockRequestHandleScope.registerTopic(token: String, id: String, webhook: TopicRegistration?): HttpResponseData {
        val email = tokens.getValue(token)
        val held = topics.getOrPut(email) { mutableSetOf() }
        val cap = topicCap
        if (id !in held && cap != null && held.size >= cap) return refuse(HttpStatusCode.Forbidden, ErrorCode.TOPIC_LIMIT, cap)
        if (webhook == null) {
            if (id in hooks) return refuse(HttpStatusCode.Conflict, ErrorCode.WRONG_TOPIC_KIND)
            return respond("", if (held.add(id)) HttpStatusCode.Created else HttpStatusCode.NoContent)
        }
        val hook = checkNotNull(webhook.webhookToken)
        return checkHook(email, id, hook, checkNotNull(webhook.vaultRevision)) ?: when {
            id !in held -> {
                held += id
                hooks[id] = hook
                respond("", HttpStatusCode.Created)
            }
            hooks[id] == null -> refuse(HttpStatusCode.Conflict, ErrorCode.WRONG_TOPIC_KIND)
            hooks[id] == hook -> respond("", HttpStatusCode.NoContent)
            else -> refuse(HttpStatusCode.Conflict, ErrorCode.WEBHOOK_TOKEN_DIFFERS)
        }
    }

    /** A webhook topic's routes: its token set, and its URL posted to; null for any other. */
    private suspend fun MockRequestHandleScope.webhookRoute(path: String, request: HttpRequestData): HttpResponseData? = when {
        request.method != HttpMethod.Post -> null
        path.startsWith(TOPICS) && path.endsWith(HOOK_TOKEN) -> {
            val update = json.decodeFromString(WebhookTokenUpdate.serializer(), request.text())
            withToken(request) { token -> setHook(token, path.removePrefix(TOPICS).removeSuffix(HOOK_TOKEN), update) }
        }
        path.startsWith(HOOK) -> postHook(path.removePrefix(HOOK), request)
        else -> null
    }

    /** Makes [update]'s token webhook topic [id]'s, which stops the one before; the same token again changes nothing. */
    private fun MockRequestHandleScope.setHook(token: String, id: String, update: WebhookTokenUpdate): HttpResponseData {
        val email = tokens.getValue(token)
        if (id !in topics[email].orEmpty()) return refuse(HttpStatusCode.NotFound, ErrorCode.UNKNOWN_TOPIC)
        if (id !in hooks) return refuse(HttpStatusCode.Conflict, ErrorCode.WRONG_TOPIC_KIND)
        checkHook(email, id, update.webhookToken, update.vaultRevision)?.let { return it }
        hooks[id] = update.webhookToken
        return respond("", HttpStatusCode.NoContent)
    }

    /**
     * Records [hook] as sent for topic [id], then refuses it as the server does: a token not in its shape, [hookRefusal], one another
     * topic has, or a [revision] that isn't the vault's now. Null when it's taken.
     */
    private fun MockRequestHandleScope.checkHook(email: String, id: String, hook: String, revision: Long): HttpResponseData? {
        hookSent += id to hook
        beforeHookSent(email)
        hookRefusal?.let { return refuse(hookRefusalStatus, it) }
        return when {
            !WhspCrypto.isValidWebhookToken(hook) -> refuse(HttpStatusCode.BadRequest, ErrorCode.BAD_WEBHOOK_TOKEN)
            hooks.any { (other, its) -> other != id && its == hook } -> refuse(HttpStatusCode.Conflict, ErrorCode.WEBHOOK_TOKEN_TAKEN)
            revision != vaults.getValue(email).revision -> refuse(HttpStatusCode.Conflict, ErrorCode.VAULT_CONFLICT)
            else -> null
        }
    }

    private suspend fun MockRequestHandleScope.postHook(hook: String, request: HttpRequestData): HttpResponseData {
        val topicId = hooks.entries.firstOrNull { it.value == hook }?.key ?: return refuse(HttpStatusCode.NotFound, ErrorCode.UNKNOWN_TOPIC)
        hooked += topicId to request.text()
        // As the real server answers a webhook post: only the stored message's id and when it runs out.
        val receipt = WebhookReceipt("h${hooked.size}", expiresAtMs = UPDATED_AT_MS + 86_400_000L)
        return respond(
            json.encodeToString(WebhookReceipt.serializer(), receipt),
            HttpStatusCode.OK,
            headersOf(HttpHeaders.ContentType, "application/json"),
        )
    }

    private fun MockRequestHandleScope.logIn(request: LoginRequest): HttpResponseData {
        val account = accounts[request.email]
        if (account == null || account.authKey != request.authKey) return refuse(HttpStatusCode.Unauthorized, ErrorCode.INVALID_CREDENTIALS)
        return session(request.email)
    }

    /** Deletes the account once `auth_key` proves it, and every session it had. */
    private suspend fun MockRequestHandleScope.deleteAccount(request: HttpRequestData): HttpResponseData {
        val body = json.decodeFromString(DeleteAccountRequest.serializer(), request.text())
        return withToken(request) { token ->
            val email = tokens.getValue(token)
            if (accounts.getValue(email).authKey != body.authKey) return@withToken refuse(HttpStatusCode.Unauthorized, ErrorCode.INVALID_CREDENTIALS)
            accounts.remove(email)
            tokens.entries.removeAll { it.value == email }
            respond("", HttpStatusCode.NoContent)
        }
    }

    private suspend fun MockRequestHandleScope.register(request: HttpRequestData, id: String): HttpResponseData {
        val body = json.decodeFromString(DeviceRegistration.serializer(), request.text())
        return withToken(request) { token ->
            val known = id in devices.value
            val cap = deviceCap
            if (!known && cap != null && devices.value.size >= cap) return@withToken refuse(HttpStatusCode.Forbidden, ErrorCode.DEVICE_LIMIT, cap)
            registrations += body
            devices.update { it + (id to (token to body)) }
            deviceTimes[id] = (deviceTimes[id]?.first ?: nowMs) to nowMs
            respond("", if (known) HttpStatusCode.NoContent else HttpStatusCode.Created)
        }
    }

    /** The account [email]'s plan, its caps and what it uses of them, as `GET /v1/account` gives them. */
    private fun MockRequestHandleScope.accountStatus(email: String): HttpResponseData {
        val status = AccountStatus(
            accountId = "a-$email",
            email = email,
            createdAtMs = UPDATED_AT_MS,
            plan = plan,
            planEndsAtMs = planEndsAtMs,
            renews = renews,
            maxTopicCount = topicCap ?: FREE_TOPICS,
            maxDeviceCount = deviceCap,
            maxDailyMessageCount = FREE_MESSAGES,
            maxTtlSeconds = DAY_SECONDS,
            topicCount = topics[email].orEmpty().size,
            todayMessageCount = published.size,
        )
        return ok(json.encodeToString(AccountStatus.serializer(), status))
    }

    /** The account's devices, most recently active first, and its cap, as `GET /v1/account/devices` gives them. */
    private fun MockRequestHandleScope.listDevices(email: String): HttpResponseData {
        val listed = devices.value.filterValues { tokens[it.first] == email }.map { (id, held) ->
            val (created, registered) = deviceTimes[id] ?: (nowMs to nowMs)
            AccountDevice(id, held.second.platform, held.second.sealedName, created, registered, registered + DEVICE_LIFETIME_MS)
        }.sortedWith(compareByDescending<AccountDevice> { it.registeredAtMs }.thenBy { it.id })
        return ok(json.encodeToString(AccountDeviceList.serializer(), AccountDeviceList(listed, deviceCap)))
    }

    /** Removes a device of the caller's account; another device's session ends with it, as the server signs it out. */
    private fun MockRequestHandleScope.removeDevice(token: String, id: String): HttpResponseData {
        val held = devices.value[id]
        if (held == null || tokens[held.first] != tokens[token]) return refuse(HttpStatusCode.NotFound, ErrorCode.NOT_FOUND)
        devices.update { it - id }
        deviceTimes -= id
        if (held.first != token) {
            tokens.remove(held.first)
            revoked += held.first
            devices.update { all -> all.filterValues { it.first != held.first } }
        }
        return respond("", HttpStatusCode.NoContent)
    }

    /** Whether an account with [email] is on the server. */
    fun hasAccount(email: String) = email in accounts

    private fun MockRequestHandleScope.session(email: String): HttpResponseData {
        val token = "whsp_tok_${++minted}"
        tokens[token] = email
        val response = AuthSessionResponse("acct_${email.hashCode().toUInt()}", email, token, vaults.getValue(email))
        return ok(json.encodeToString(AuthSessionResponse.serializer(), response))
    }

    private inline fun MockRequestHandleScope.withToken(request: HttpRequestData, block: (String) -> HttpResponseData): HttpResponseData {
        val token = request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")
        if (token == null || token !in tokens) return refuse(HttpStatusCode.Unauthorized, ErrorCode.INVALID_TOKEN)
        return block(token)
    }

    private fun MockRequestHandleScope.ok(body: String) = respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun MockRequestHandleScope.config() = if (configFails) {
        respond("", HttpStatusCode.ServiceUnavailable)
    } else {
        ok(json.encodeToString(ServerPublicConfig.serializer(), ServerPublicConfig(1, allowSignup, siteKey)))
    }

    private fun MockRequestHandleScope.refuse(status: HttpStatusCode, code: String, limit: Int? = null) =
        respond(json.encodeToString(RelayError.serializer(), RelayError(code, code, limit)), status, headersOf(HttpHeaders.ContentType, "application/json"))

    private suspend fun HttpRequestData.text() = body.toByteArray().decodeToString()

    private companion object {
        const val DEVICES = "/v1/account/devices/"
        const val TOPICS = "/v1/account/topics/"
        const val RELAY = "/v1/topics/"
        const val HOOK = "/v1/hook/"
        const val HOOK_TOKEN = "/webhook-token"
        const val UPDATED_AT_MS = 1_796_472_000_000L
        const val DEVICE_LIFETIME_MS = 60 * 86_400_000L

        // The free plan's caps, as whsp.dev sets them.
        const val FREE_TOPICS = 5
        const val FREE_MESSAGES = 250
        const val DAY_SECONDS = 86_400
    }
}

/** A [SecretStore] in memory: what the keystore would seal. */
class MemorySecretStore(var bytes: ByteArray? = null) : SecretStore {
    override suspend fun read(): ByteArray? = bytes

    override suspend fun write(secret: ByteArray) {
        bytes = secret
    }

    override suspend fun clear() {
        bytes = null
    }
}

class MemoryPreferences(
    override var email: String? = null,
    override var theme: ThemeChoice = ThemeChoice.System,
    override var notificationsAsked: Boolean = false,
    override var notificationsCardHidden: Boolean = false,
    override var changesSeen: String? = null,
    override var deviceId: String? = null,
    override var pushRegisteredFor: String? = null,
    override var pushAddress: String? = null,
    override var pushRegisteredAtMs: Long = 0,
) : Preferences
