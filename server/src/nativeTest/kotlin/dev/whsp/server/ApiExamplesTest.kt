package dev.whsp.server

import dev.whsp.core.AuthSessionResponse
import dev.whsp.core.DeleteAccountRequest
import dev.whsp.core.DeviceMintTokenRequest
import dev.whsp.core.DevicePairStartRequest
import dev.whsp.core.DevicePairStartResponse
import dev.whsp.core.DeviceRegistration
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.LivePingFrame
import dev.whsp.core.LiveSubscribeFrame
import dev.whsp.core.LoginRequest
import dev.whsp.core.MinVersions
import dev.whsp.core.NotificationPayload
import dev.whsp.core.PutVaultRequest
import dev.whsp.core.RecoveryChallengeRequest
import dev.whsp.core.TopicKind
import dev.whsp.core.TopicRegistration
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspCrypto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import kotlinx.coroutines.withTimeout
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import platform.posix.getenv
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * `protocol/api-examples/`: what the server really answers on each route a client decodes, and each event the account socket sends,
 * read by the web's `examples.test.ts`. Each answer must keep its example's shape (its fields and their JSON types), so a field
 * renamed, dropped or retyped here fails until the example is rewritten and the web reads it. `WHSP_UPDATE_EXAMPLES=1` rewrites only
 * the examples whose shape changed, adds new ones and deletes those no longer recorded: their ids and keys are random, so rewriting
 * an unchanged one would only bury the change that matters in the diff.
 */
class ApiExamplesTest {
    @Test
    fun `every route a client decodes answers in the shape its example records`() {
        val recorded = linkedMapOf<String, JsonObject>()
        val clock = MutableClock()
        withServer(config = CONFIG, clock = clock, captcha = { it == HUMAN }) { _, client ->
            ExampleRecorder(client, clock, recorded).recordAll()
        }
        val liveClock = MutableClock()
        withLiveServer(clock = liveClock) { _, client, ws -> ExampleRecorder(client, liveClock, recorded).recordLiveEvents(ws) }

        val dir = Path(projectRoot, "protocol/api-examples")
        val files = SystemFileSystem.list(dir).filter { it.name.endsWith(".json") }.associateBy { it.name.removeSuffix(".json") }
        val changes = recorded.mapNotNull { (name, example) ->
            val file = files[name] ?: return@mapNotNull name to listOf("new example")
            val was = Json.parseToJsonElement(SystemFileSystem.source(file).buffered().use { it.readString() }).jsonObject
            exampleDifferences(was, example).takeIf { it.isNotEmpty() }?.let { name to it }
        }.toMap()
        val gone = files.keys - recorded.keys
        if (updating()) {
            gone.forEach { SystemFileSystem.delete(files.getValue(it)) }
            changes.keys.forEach { name ->
                val text = PRETTY.encodeToString(JsonObject.serializer(), recorded.getValue(name)) + "\n"
                SystemFileSystem.sink(Path(dir, "$name.json")).buffered().use { it.writeString(text) }
            }
            return
        }
        assertTrue(gone.isEmpty(), "examples no longer recorded: $gone (WHSP_UPDATE_EXAMPLES=1 deletes them)")
        assertTrue(
            changes.isEmpty(),
            "answers no longer as their examples record (WHSP_UPDATE_EXAMPLES=1 rewrites those):\n" +
                changes.entries.joinToString("\n") { (name, differences) -> "$name: ${differences.joinToString("; ")}" },
        )
    }

    @Test
    fun `a shape difference names the field and the types`() {
        val was = Json.parseToJsonElement("""{"a":1,"b":[{"c":"x"}],"d":null}""")
        val now = Json.parseToJsonElement("""{"a":"1","b":[{"e":true}],"d":null,"f":2}""")
        assertEquals(
            listOf("body.a: was number, now string", "body.b[0].c: missing now", "body.b[0].e: new", "body.f: new"),
            shapeDifferences("body", was, now),
        )
    }

    @Test
    fun `an array is compared item by item and by its length`() {
        val was = Json.parseToJsonElement("""[{"a":1},{"b":"x"}]""")
        assertEquals(emptyList(), shapeDifferences("body", was, Json.parseToJsonElement("""[{"a":2},{"b":"y"}]""")))
        assertEquals(
            listOf("body[1].b: was string, now null", "body: 2 items, now 3"),
            shapeDifferences("body", was, Json.parseToJsonElement("""[{"a":1},{"b":null},{"c":3}]""")),
        )
    }
}

/** A server with a value for everything the clients read, so that few fields are recorded as `null` and their type goes unchecked. */
private val CONFIG = ServerConfig(
    turnstileSiteKey = "0x4AAAAAAAexample",
    turnstileSecret = "0x4AAAAAAAexample-secret", // never used: the test passes its own verifier
    maxTopics = 2,
    dailyMessages = 250,
    stripeWebhookSecret = STRIPE_SECRET,
    upgradeMonthlyUrl = "https://buy.stripe.com/test_monthly",
    upgradeYearlyUrl = "https://buy.stripe.com/test_yearly",
    adminEmail = "admin@example.com",
    // Not the CLI's: with all three of Android, iOS and the CLI set, a request without `Whsp-Client` is refused.
    minVersions = MinVersions(android = "1.4.0", ios = "1.4.0", bridge = "1.4.0"),
)

private const val STRIPE_SECRET = "whsec_example"

/** The human check's pass, as the fake verifier takes it. */
private const val HUMAN = "turnstile-pass"

private const val MONTH_MS = 30 * 86_400_000L

private val PRETTY = Json { prettyPrint = true }

@OptIn(ExperimentalForeignApi::class)
private fun updating() = getenv("WHSP_UPDATE_EXAMPLES")?.toKString() == "1"

/** What makes [now] another example than [was]: its request, its status, or its body's shape. */
private fun exampleDifferences(was: JsonObject, now: JsonObject): List<String> = buildList {
    if (was["request"] != now["request"]) add("request was ${was["request"]}, now ${now["request"]}")
    if (was["status"] != now["status"]) add("status was ${was["status"]}, now ${now["status"]}")
    addAll(shapeDifferences("body", was.getValue("body"), now.getValue("body")))
}

/**
 * Each answer, named for its example file; every request whose answer is kept goes through [record], which asserts its status. The
 * admin is the account most routes are recorded with; a paying account, a payment no account matches and a deleted account's
 * subscription give the admin's lists an item each.
 */
private class ExampleRecorder(private val client: HttpClient, private val clock: MutableClock, private val recorded: MutableMap<String, JsonObject>) {
    suspend fun recordAll() {
        record("config", "GET /v1/config", client.get("/v1/config"))
        payments()
        val admin = testAccount("admin@example.com")
        val token = session(admin)
        val revision = vault(token)
        topics(token, revision)
        devices(token, admin)
        pairing(token)
        record("admin-accounts", "GET /v1/admin/accounts", client.get("/v1/admin/accounts") { bearer(token) })
        recovery(admin)
        record("refusal", "GET /v1/account", client.get("/v1/account") { bearer("not-a-session") }, HttpStatusCode.Unauthorized)
    }

    /**
     * The account the server knows most about, signed up first so the admin's list starts with it: Pro bought monthly, renewing,
     * with its Stripe customer. Then a payment no account matches, and an account deleted while its subscription still bills.
     */
    private suspend fun payments() {
        val payer = signUp(testAccount("payer@example.com"))
        stripe(checkout("cs_1", payer.accountId, "payer@example.com", "cus_1", "sub_1"))
        stripe(invoice("in_1", "cus_1", "sub_1"))
        record("account", "GET /v1/account", client.get("/v1/account") { bearer(payer.token) })

        stripe(checkout("cs_2", null, "stranger@example.com", "cus_2", "sub_2"))

        val leaving = testAccount("gone@example.com")
        val gone = signUp(leaving)
        stripe(checkout("cs_3", gone.accountId, "gone@example.com", "cus_3", "sub_3"))
        stripe(invoice("in_3", "cus_3", "sub_3"))
        val keys = WhspAccountCrypto.deriveMasterKeys(leaving.request.email, leaving.password, TEST_ITERATIONS)
        val deleted = client.delete("/v1/account") {
            bearer(gone.token)
            json()
            setBody(DeleteAccountRequest(keys.authKey))
        }
        assertEquals(HttpStatusCode.NoContent, deleted.status, deleted.bodyAsText())
        clock.now += 1_000
    }

    private suspend fun signUp(account: TestAccount): AuthSessionResponse {
        val response = client.post("/v1/auth/signup") {
            json()
            setBody(account.request.copy(turnstileToken = HUMAN))
        }
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        return response.body()
    }

    /** Signs [account] up and in again, giving the first session's token. */
    private suspend fun session(account: TestAccount): String {
        val signup = client.post("/v1/auth/signup") {
            json()
            setBody(account.request.copy(turnstileToken = HUMAN))
        }
        val token = record("signup", "POST /v1/auth/signup", signup, HttpStatusCode.Created).body<AuthSessionResponse>().token
        val keys = WhspAccountCrypto.deriveMasterKeys(account.request.email, account.password, TEST_ITERATIONS)
        val login = client.post("/v1/auth/login") {
            json()
            setBody(LoginRequest(account.request.email, keys.authKey))
        }
        record("login", "POST /v1/auth/login", login)
        return token
    }

    /** Reads the vault and saves it unchanged, giving its new revision. */
    private suspend fun vault(token: String): Long {
        val vault = record("vault", "GET /v1/account/vault", client.get("/v1/account/vault") { bearer(token) }).body<EncryptedVaultRecord>()
        val saved = client.put("/v1/account/vault") {
            bearer(token)
            json()
            setBody(PutVaultRequest(vault.revision, vault.encryptedVault))
        }
        return record("put-vault", "PUT /v1/account/vault", saved).body<EncryptedVaultRecord>().revision
    }

    /** A sealed topic and a webhook topic, a message to each, the history that holds them, and a free account past its topic cap. */
    private suspend fun topics(token: String, revision: Long) {
        val sealed = client.registerAnother(token)
        clock.now += 1_000 // so oldest first puts the sealed topic first, whatever the ids
        val hookKeys = WhspCrypto.generateTopicKeyPair()
        val hook = WhspCrypto.newWebhookToken()
        val registered = client.put("/v1/account/topics/${hookKeys.topicId}") {
            bearer(token)
            json()
            setBody(TopicRegistration(TopicKind.WEBHOOK, hookKeys.publicKey, hook, revision))
        }
        assertEquals(HttpStatusCode.Created, registered.status, registered.bodyAsText())
        record("topics", "GET /v1/account/topics", client.get("/v1/account/topics") { bearer(token) })

        val envelope = """{"ciphertext":"${WhspCrypto.seal(sealed.keys.publicKey, NotificationPayload(body = "Backup done"))}"}"""
        val published = client.post("/v1/topics/${sealed.topicId}") {
            json()
            setBody(envelope)
        }
        record("publish", "POST /v1/topics/{topicId}", published, HttpStatusCode.Accepted)
        val webhook = client.post("/v1/hook/$hook") {
            json()
            setBody("""{"title":"Disk","body":"92% full","priority":4}""")
        }
        record("publish-webhook", "POST /v1/hook/{token}", webhook)
        record("history", "GET /v1/account/messages", client.get("/v1/account/messages?limit=50") { bearer(token) })

        val free = signUp(testAccount("free@example.com")).token
        repeat(CONFIG.maxTopics) { client.registerAnother(free) }
        val over = client.put("/v1/account/topics/${WhspCrypto.generateTopicKeyPair().topicId}") { bearer(free) }
        record("refusal-limit", "PUT /v1/account/topics/{topicId}", over, HttpStatusCode.Forbidden)
    }

    private suspend fun devices(token: String, account: TestAccount) {
        val name = WhspAccountCrypto.sealDeviceName(account.vaultDataKey, "browser-0001", "Firefox on a Mac")
        val device = DeviceRegistration("web", "https://fcm.googleapis.com/fcm/send/example", sealedName = name, webPushKeys = browserKeys())
        val put = client.put("/v1/account/devices/browser-0001") {
            bearer(token)
            json()
            setBody(device)
        }
        assertEquals(HttpStatusCode.Created, put.status, put.bodyAsText())
        record("devices", "GET /v1/account/devices", client.get("/v1/account/devices") { bearer(token) })
    }

    /** A CLI's pairing as the browser sees it: the lookup, then the token minted for it. */
    private suspend fun pairing(token: String) {
        val cliKeys = WhspAccountCrypto.generatePairingKeyPair()
        val started = client.post("/v1/auth/device/start") {
            json()
            setBody(DevicePairStartRequest(cliKeys.publicKey))
        }
        assertEquals(HttpStatusCode.Created, started.status, started.bodyAsText())
        val userCode = started.body<DevicePairStartResponse>().userCode
        record("pairing-lookup", "GET /v1/auth/device/lookup", client.get("/v1/auth/device/lookup?code=$userCode") { bearer(token) })
        val minted = client.post("/v1/auth/device/mint-token") {
            json()
            bearer(token)
            setBody(DeviceMintTokenRequest(userCode))
        }
        record("pairing-mint-token", "POST /v1/auth/device/mint-token", minted)
    }

    private suspend fun recovery(account: TestAccount) {
        val recovery = WhspAccountCrypto.deriveRecoveryKeys(account.recoveryKey)
        val challenge = client.post("/v1/auth/recover/challenge") {
            json()
            setBody(RecoveryChallengeRequest(account.request.email, recovery.recoveryAuthKey))
        }
        record("recover-challenge", "POST /v1/auth/recover/challenge", challenge)
        record("recover-complete", "POST /v1/auth/recover/complete", client.recoverResponse(account))
    }

    /**
     * Each event the account socket sends, as the web follows it (`since`, docs/PROTOCOL.md §3, Sync): a stored message and
     * `synced`, `pong` for a ping, then a deleted message's `removed` and an unregistered topic's `topic_removed`.
     */
    suspend fun recordLiveEvents(ws: String) {
        val owned = client.ownedTopic("live@example.com")
        val other = client.registerAnother(owned.token)
        val stored = client.publish(owned, "stored")
        client.webSocket("$ws/v1/account/ws") {
            send(Frame.Text(whspJson.encodeToString(LiveSubscribeFrame(token = owned.token, since = 0, client = "web/1.4.0"))))
            recordEvent("message")
            recordEvent("synced")
            send(Frame.Text(whspJson.encodeToString(LivePingFrame())))
            recordEvent("pong")
            client.delete("/v1/topics/${owned.topicId}/messages/${stored.id}") { bearer(owned.token) }
            recordEvent("removed")
            client.delete("/v1/account/topics/${other.topicId}") { bearer(owned.token) }
            recordEvent("topic_removed")
        }
    }

    /** Records the next frame, which must be an event of [type], as `live-<type>`. */
    private suspend fun DefaultClientWebSocketSession.recordEvent(type: String) {
        val frame = withTimeout(WAIT_MS) { incoming.receive() }
        val event = Json.parseToJsonElement(assertIs<Frame.Text>(frame, "expected a text frame").readText()).jsonObject
        assertEquals(type, event["type"]?.jsonPrimitive?.content, "the next event: $event")
        recorded["live-${type.replace('_', '-')}"] = example("WS /v1/account/ws", HttpStatusCode.SwitchingProtocols, event)
    }

    suspend fun record(name: String, request: String, response: HttpResponse, status: HttpStatusCode = HttpStatusCode.OK): HttpResponse {
        val text = response.bodyAsText()
        assertEquals(status, response.status, "$name: $text")
        recorded[name] = example(request, status, Json.parseToJsonElement(text))
        return response
    }

    private fun example(request: String, status: HttpStatusCode, body: JsonElement) = buildJsonObject {
        put("request", request)
        put("status", status.value)
        put("body", body)
    }

    /** Posts [body] to the Stripe webhook as Stripe does, signed with the server's secret. */
    private suspend fun stripe(body: String) {
        val t = clock.now / 1000
        val v1 = ServerCrypto.hmacSha256(STRIPE_SECRET.encodeToByteArray(), "$t.$body".encodeToByteArray()).toHexString()
        val response = client.post("/v1/stripe/webhook") {
            header("Stripe-Signature", "t=$t,v1=$v1")
            setBody(body)
        }
        assertEquals(HttpStatusCode.NoContent, response.status, response.bodyAsText())
    }

    private fun event(id: String, type: String, data: String) = """{"id":"evt_$id","type":"$type","created":${clock.now / 1000},"data":{"object":$data}}"""

    private fun checkout(id: String, accountId: String?, email: String, customer: String, subscription: String) = event(
        id,
        "checkout.session.completed",
        """{"id":"$id","object":"checkout.session","payment_status":"paid",""" +
            """"client_reference_id":${accountId?.let { "\"$it\"" } ?: "null"},"metadata":{"product":"${Payments.PRODUCT}"},""" +
            """"customer":"$customer","subscription":"$subscription","customer_details":{"email":"$email"},""" +
            """"amount_total":300,"currency":"eur","payment_intent":null}""",
    )

    /** A month of [subscription] paid from now. */
    private fun invoice(id: String, customer: String, subscription: String) = event(
        id,
        "invoice.paid",
        """{"id":"$id","object":"invoice","customer":"$customer","amount_paid":300,"currency":"eur",""" +
            """"billing_reason":"subscription_create","payment_intent":null,""" +
            """"parent":{"subscription_details":{"subscription":"$subscription","metadata":{"product":"${Payments.PRODUCT}"}}},""" +
            """"lines":{"data":[{"amount":300,"period":{"start":${clock.now / 1000},"end":${(clock.now + MONTH_MS) / 1000}}}]}}""",
    )
}

/**
 * How [now] differs in shape from [was]: fields gone or new, and JSON types changed. Arrays are compared item by item, since the
 * recording makes the same items every time; a different length says so.
 */
internal fun shapeDifferences(at: String, was: JsonElement, now: JsonElement): List<String> = when {
    was is JsonObject && now is JsonObject ->
        (was.keys + now.keys).sorted().flatMap { key ->
            val a = was[key]
            val b = now[key]
            when {
                a == null -> listOf("$at.$key: new")
                b == null -> listOf("$at.$key: missing now")
                else -> shapeDifferences("$at.$key", a, b)
            }
        }
    was is JsonArray && now is JsonArray ->
        was.zip(now).flatMapIndexed { i, (a, b) -> shapeDifferences("$at[$i]", a, b) } +
            listOfNotNull("$at: ${was.size} items, now ${now.size}".takeIf { was.size != now.size })
    jsonType(was) == jsonType(now) -> emptyList()
    else -> listOf("$at: was ${jsonType(was)}, now ${jsonType(now)}")
}

private fun jsonType(element: JsonElement): String = when (element) {
    is JsonObject -> "object"
    is JsonArray -> "array"
    JsonNull -> "null"
    is JsonPrimitive -> when {
        element.isString -> "string"
        element.booleanOrNull != null -> "boolean"
        else -> "number"
    }
}
