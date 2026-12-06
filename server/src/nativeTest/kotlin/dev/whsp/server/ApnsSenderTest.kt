package dev.whsp.server

import dev.whsp.core.PushCrypto
import dev.whsp.core.RelayMessage
import dev.whsp.core.WebPushKeys
import dev.whsp.core.WebPushPayload
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.EC
import dev.whyoleg.cryptography.algorithms.ECDH
import dev.whyoleg.cryptography.algorithms.ECDSA
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.random.CryptographyRandom
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// The APNs sender against a stand-in for Apple's two services, with an iPhone's push keys made here and a team key made here too.

private const val KEY_ID = "ABC123DEFG"
private const val TEAM_ID = "TEAM123456"
private const val TOPIC = "dev.whsp.app"
private const val PRODUCTION = "https://apns.example.com"
private const val DEVELOPMENT = "https://sandbox.apns.example.com"

/** A team's APNs key as Apple's `.p8` holds it (PKCS#8 PEM), with the public half to check what it signed. */
private val teamKey by lazy { CryptographyProvider.Default.get(ECDSA).keyPairGenerator(EC.Curve.P256).generateKeyBlocking() }
private val teamKeyPem: String by lazy { teamKey.privateKey.encodeToByteArrayBlocking(EC.PrivateKey.Format.PEM).decodeToString() }

private fun settings() = ApnsSettings(teamKeyPem, KEY_ID, TEAM_ID, TOPIC)

/** An iPhone's registration: its device token, and the push keys only the phone holds the private half of. */
private class Iphone(val token: String = "0123456789abcdef".repeat(4), environment: String? = "production", withKeys: Boolean = true) {
    private val pair = CryptographyProvider.Default.get(ECDH).keyPairGenerator(EC.Curve.P256).generateKeyBlocking()
    private val publicKey = pair.publicKey.encodeToByteArrayBlocking(EC.PublicKey.Format.RAW)
    private val privateKey = pair.privateKey.encodeToByteArrayBlocking(EC.PrivateKey.Format.RAW)
    private val auth = CryptographyRandom.nextBytes(16)
    private val keys = WebPushKeys(base64Url.encode(publicKey), base64Url.encode(auth))

    val target = PushTarget("iphone-0001", token, emptySet(), "ios", keys.takeIf { withKeys }, environment)

    /** What the phone's notification extension reads from the `whsp` field of [body]. */
    fun open(body: String): WebPushPayload {
        val sealed = base64Url.decode(blobOf(body))
        return whspJson.decodeFromString(WebPushPayload.serializer(), webPushDecrypt(sealed, privateKey, publicKey, auth).decodeToString())
    }
}

private fun blobOf(body: String): String = Json.parseToJsonElement(body).jsonObject.getValue("whsp").jsonPrimitive.content

/** One request as APNs got it. */
private class ApnsRequest(val url: String, val headers: Map<String, String>, val body: String) {
    val providerToken get() = headers.getValue(HttpHeaders.Authorization).removePrefix("bearer ")
}

private class Answer(val status: HttpStatusCode, val reason: String? = null, val retryAfter: String? = null, val body: String? = null)

private fun refusal(status: HttpStatusCode, reason: String, retryAfter: String? = null) = Answer(status, reason, retryAfter)

/** Apple, faked: answers each push with the next of [answers], the last one again once they run out, and keeps what it got. */
private class FakeApple(vararg answers: Answer = arrayOf(Answer(HttpStatusCode.OK)), val clock: MutableClock = MutableClock()) {
    private val queue = answers.toMutableList()
    val requests = mutableListOf<ApnsRequest>()

    val http = HttpClient(
        MockEngine { request ->
            val body = (request.body as OutgoingContent.ByteArrayContent)
            val headers = request.headers.entries().associate { it.key to it.value.single() } +
                (HttpHeaders.ContentType to body.contentType.toString())
            requests += ApnsRequest(request.url.toString(), headers, body.bytes().decodeToString())
            val answer = if (queue.size > 1) queue.removeAt(0) else queue.single()
            val text = answer.body ?: answer.reason?.let { """{"reason":"$it"}""" }.orEmpty()
            respond(text, answer.status, answer.retryAfter?.let { headersOf(HttpHeaders.RetryAfter, it) } ?: headersOf())
        },
    )
    val providerToken = ApnsProviderToken(settings(), clock)
    val sender = ApnsSender(TOPIC, providerToken, http, clock, PRODUCTION, DEVELOPMENT)

    fun send(iphone: Iphone = Iphone(), wakeUp: WakeUp = WakeUp(3, 3_600, newest = message())): PushResult = runBlocking { sender.send(iphone.target, wakeUp) }
}

private fun message(ciphertext: String = "sealed") = RelayMessage(id = "msg-1", topicId = "topic-1", ciphertext = ciphertext, createdAtMs = 5, seq = 9)

/** The two JSON parts of [jwt], and whether the team's key signed it. */
private fun readJwt(jwt: String): Triple<String, String, Boolean> {
    val (header, claims, signature) = jwt.split('.')
    val signed = teamKey.publicKey.signatureVerifier(SHA256, ECDSA.SignatureFormat.RAW)
        .tryVerifySignatureBlocking("$header.$claims".encodeToByteArray(), base64Url.decode(signature))
    return Triple(base64Url.decode(header).decodeToString(), base64Url.decode(claims).decodeToString(), signed)
}

private const val MINUTE_MS = 60_000L

class ApnsSenderTest {
    @Test
    fun `a push is a placeholder alert carrying the burst's newest message sealed for the phone alone`() {
        val apple = FakeApple()
        val iphone = Iphone()
        assertEquals(PushResult.Sent, apple.send(iphone, WakeUp(3, 3_600, count = 3, newest = message())))

        val request = apple.requests.single()
        assertEquals("$PRODUCTION/3/device/${iphone.token}", request.url)
        val blob = blobOf(request.body)
        assertEquals(
            """{"aps":{"alert":{"loc-key":"push_placeholder"},"mutable-content":1,"interruption-level":"active","sound":"default"},"whsp":"$blob"}""",
            request.body,
        )
        assertEquals(ApnsSender.BLOB_CHARS, blob.length)
        assertEquals(ApnsSender.BLOB_BYTES, base64Url.decode(blob).size)
        assertEquals(WebPushPayload(3, "topic-1", message().copy(seq = null)), iphone.open(request.body))

        assertEquals(TOPIC, request.headers["apns-topic"])
        assertEquals("alert", request.headers["apns-push-type"])
        assertEquals("10", request.headers["apns-priority"])
        assertEquals((apple.clock.now / 1000 + 3_600).toString(), request.headers["apns-expiration"])
        assertEquals("application/json", request.headers[HttpHeaders.ContentType])
        // A collapse id would replace a notification already showing on the phone.
        assertFalse("apns-collapse-id" in request.headers)
        assertTrue(request.headers.getValue(HttpHeaders.Authorization).startsWith("bearer "))
    }

    @Test
    fun `the phone's own code opens what the sender sealed for the keys it registered`() = runBlocking {
        // The app's side of the contract (core's PushCrypto, which the notification extension runs), not this file's stand-in.
        val keys = PushCrypto.generateKeys()
        val apple = FakeApple()
        val target = PushTarget("iphone-0001", "0123456789abcdef".repeat(4), emptySet(), "ios", keys.registered, "development")
        assertEquals(PushResult.Sent, apple.sender.send(target, WakeUp(5, 3_600, count = 2, newest = message())))

        val opened = PushCrypto.decrypt(base64Url.decode(blobOf(apple.requests.single().body)), keys).decodeToString()
        assertEquals(WebPushPayload(2, "topic-1", message().copy(seq = null)), whspJson.decodeFromString(WebPushPayload.serializer(), opened))
    }

    @Test
    fun `a token goes to the service its build belongs to`() {
        val apple = FakeApple()
        apple.send(Iphone(environment = "production"))
        apple.send(Iphone(token = "ab".repeat(80), environment = "development"))
        assertEquals(listOf("$PRODUCTION/3/device/${"0123456789abcdef".repeat(4)}", "$DEVELOPMENT/3/device/${"ab".repeat(80)}"), apple.requests.map { it.url })
        assertEquals("https://api.push.apple.com", ApnsSender.PRODUCTION_URL)
        assertEquals("https://api.sandbox.push.apple.com", ApnsSender.DEVELOPMENT_URL)
    }

    @Test
    fun `each priority has its interruption level its sound and its apns priority`() {
        val apple = FakeApple()
        for (priority in 1..5) apple.send(wakeUp = WakeUp(priority, 60, newest = message()))
        val seen = apple.requests.map { request ->
            val aps = Json.parseToJsonElement(request.body).jsonObject.getValue("aps").jsonObject
            Triple(aps.getValue("interruption-level").jsonPrimitive.content, aps["sound"]?.jsonPrimitive?.content, request.headers["apns-priority"])
        }
        val expected = listOf(
            Triple("passive", null, "5"),
            Triple("active", null, "5"),
            Triple("active", "default", "10"),
            Triple("time-sensitive", "default", "10"),
            Triple("time-sensitive", "default", "10"),
        )
        assertEquals(expected, seen)
        val quiet = apple.requests.first().body
        assertEquals("""{"aps":{"alert":{"loc-key":"push_placeholder"},"mutable-content":1,"interruption-level":"passive"},"whsp":"${blobOf(quiet)}"}""", quiet)
    }

    @Test
    fun `the longest body is the 4096 bytes apns takes and every blob is as long`() {
        val apple = FakeApple()
        for (priority in 1..5) apple.send(wakeUp = WakeUp(priority, 60, count = priority, newest = message("x".repeat(priority * 500))))
        assertEquals(List(5) { ApnsSender.BLOB_CHARS }, apple.requests.map { blobOf(it.body).length })
        assertEquals(ApnsSender.MAX_BODY_BYTES, apple.requests.maxOf { it.body.encodeToByteArray().size })
        assertEquals(4096, ApnsSender.MAX_BODY_BYTES)

        assertEquals(2971 to 3962, ApnsSender.BLOB_BYTES to ApnsSender.BLOB_CHARS)
        assertEquals(ApnsSender.BLOB_CHARS, base64Url.encode(ByteArray(ApnsSender.BLOB_BYTES)).length)
        // One byte more of blob and the longest body wouldn't fit.
        val longer = ApnsSender.body(5, base64Url.encode(ByteArray(ApnsSender.BLOB_BYTES + 1)))
        assertTrue(longer.length > ApnsSender.MAX_BODY_BYTES)
    }

    @Test
    fun `a message too long to fit goes without it and the push is as long`() {
        val apple = FakeApple()
        val iphone = Iphone()
        val room = WebPushCrypto.maxPlaintext(ApnsSender.BLOB_BYTES)
        val empty = whspJson.encodeToString(WebPushPayload.serializer(), WebPushPayload(1, "topic-1", message("").copy(seq = null))).length
        apple.send(iphone, WakeUp(2, 60, newest = message("x".repeat(room - empty))))
        apple.send(iphone, WakeUp(2, 60, newest = message("x".repeat(room - empty + 1))))

        val (fits, tooLong) = apple.requests.map { iphone.open(it.body) }
        assertEquals(room - empty, fits.message?.ciphertext?.length)
        assertEquals(1 to "topic-1", tooLong.messageCount to tooLong.topicId)
        assertNull(tooLong.message)
        assertEquals(listOf(ApnsSender.BLOB_CHARS, ApnsSender.BLOB_CHARS), apple.requests.map { blobOf(it.body).length })
    }

    @Test
    fun `a push expires with its wake-up and at most 30 days on`() {
        val apple = FakeApple()
        apple.send(wakeUp = WakeUp(1, 7_200, newest = message()))
        apple.send(wakeUp = WakeUp(1, 40L * 86_400, newest = message()))
        val now = apple.clock.now / 1000
        assertEquals(listOf("${now + 7_200}", "${now + 30L * 86_400}"), apple.requests.map { it.headers["apns-expiration"] })
    }

    @Test
    fun `a token apple no longer knows or never did is gone`() {
        assertEquals(PushResult.Gone, FakeApple(refusal(HttpStatusCode.Gone, "Unregistered")).send())
        assertEquals(PushResult.Gone, FakeApple(Answer(HttpStatusCode.Gone, body = """{"reason":"Unregistered","timestamp":1800000000000}""")).send())
        assertEquals(PushResult.Gone, FakeApple(refusal(HttpStatusCode.BadRequest, "BadDeviceToken")).send())
        assertEquals(PushResult.Gone, FakeApple(refusal(HttpStatusCode.BadRequest, "DeviceTokenNotForTopic")).send())
    }

    @Test
    fun `a device without push keys or an environment is gone and nothing is sent`() {
        val apple = FakeApple()
        assertEquals(PushResult.Gone, apple.send(Iphone(withKeys = false)))
        assertEquals(PushResult.Gone, apple.send(Iphone(environment = null)))
        assertEquals(PushResult.Gone, apple.send(Iphone(environment = "sandbox")))
        assertEquals(emptyList(), apple.requests)
    }

    @Test
    fun `busy or failing apns is retried with its retry-after`() {
        assertEquals(PushResult.Retry(30_000), FakeApple(refusal(HttpStatusCode.TooManyRequests, "TooManyRequests", "30")).send())
        assertEquals(PushResult.Retry(null), FakeApple(refusal(HttpStatusCode.TooManyRequests, "TooManyProviderTokenUpdates")).send())
        assertEquals(PushResult.Retry(null), FakeApple(refusal(HttpStatusCode.ServiceUnavailable, "ServiceUnavailable")).send())
        assertEquals(PushResult.Retry(null), FakeApple(Answer(HttpStatusCode.InternalServerError, body = "not json")).send())
    }

    @Test
    fun `any other refusal fails without deleting the device and says only apple's reason`() {
        assertEquals(PushResult.Failed("APNs answered HTTP 400 TopicDisallowed"), FakeApple(refusal(HttpStatusCode.BadRequest, "TopicDisallowed")).send())
        assertEquals(PushResult.Failed("APNs answered HTTP 413 PayloadTooLarge"), FakeApple(refusal(HttpStatusCode.PayloadTooLarge, "PayloadTooLarge")).send())
        val wrongKey = FakeApple(refusal(HttpStatusCode.Forbidden, "InvalidProviderToken"))
        assertEquals(PushResult.Failed("APNs answered HTTP 403 InvalidProviderToken"), wrongKey.send())
        assertEquals(1, wrongKey.requests.size)
        // A reason that isn't one of Apple's words isn't repeated, nor is a body that isn't JSON.
        assertEquals(PushResult.Failed("APNs answered HTTP 400"), FakeApple(refusal(HttpStatusCode.BadRequest, "token 0123abcd refused")).send())
        assertEquals(PushResult.Failed("APNs answered HTTP 400"), FakeApple(Answer(HttpStatusCode.BadRequest, body = "<html>")).send())
        // BadDeviceToken means gone only as a 400.
        assertEquals(PushResult.Failed("APNs answered HTTP 403 BadDeviceToken"), FakeApple(refusal(HttpStatusCode.Forbidden, "BadDeviceToken")).send())
    }

    @Test
    fun `the provider token is signed by the team's key and kept for 50 minutes`() {
        val apple = FakeApple()
        apple.send()
        apple.clock.now += 49 * MINUTE_MS
        apple.send()
        apple.clock.now += 1 * MINUTE_MS
        apple.send()
        apple.send()

        val tokens = apple.requests.map { it.providerToken }
        val (first, second, third) = tokens
        assertEquals(first, second)
        assertNotEquals(first, third)
        assertEquals(third, tokens.last())
        val start = apple.clock.now / 1000 - 50 * 60
        assertEquals(Triple("""{"alg":"ES256","kid":"$KEY_ID"}""", """{"iss":"$TEAM_ID","iat":$start}""", true), readJwt(first))
        assertEquals(Triple("""{"alg":"ES256","kid":"$KEY_ID"}""", """{"iss":"$TEAM_ID","iat":${start + 50 * 60}}""", true), readJwt(third))
    }

    @Test
    fun `a clock set back makes the provider token again`() {
        val apple = FakeApple()
        apple.send()
        apple.clock.now -= 5 * MINUTE_MS
        apple.send()
        val (first, second) = apple.requests.map { it.providerToken }
        assertNotEquals(first, second)
    }

    @Test
    fun `an expired provider token is made again and the push tried once more`() {
        val apple = FakeApple(Answer(HttpStatusCode.OK), refusal(HttpStatusCode.Forbidden, "ExpiredProviderToken"), Answer(HttpStatusCode.OK))
        apple.send()
        apple.clock.now += 30 * MINUTE_MS
        assertEquals(PushResult.Sent, apple.send())
        assertEquals(PushResult.Sent, apple.send())

        val (first, refused, retried) = apple.requests
        assertEquals(first.providerToken, refused.providerToken)
        assertNotEquals(refused.providerToken, retried.providerToken)
        assertEquals(listOf(retried.providerToken, 4), listOf(apple.requests.last().providerToken, apple.requests.size))
        assertEquals(refused.url to refused.body, retried.url to retried.body)
        assertEquals(true, readJwt(retried.providerToken).third)
    }

    @Test
    fun `a provider token still called expired fails after one more try`() {
        val apple = FakeApple(Answer(HttpStatusCode.OK), refusal(HttpStatusCode.Forbidden, "ExpiredProviderToken"))
        apple.send()
        apple.clock.now += 20 * MINUTE_MS
        assertEquals(PushResult.Failed("APNs answered HTTP 403 ExpiredProviderToken"), apple.send())
        assertEquals(3, apple.requests.size)
    }

    @Test
    fun `a provider token under 20 minutes old is not made again`() {
        val apple = FakeApple(refusal(HttpStatusCode.Forbidden, "ExpiredProviderToken"))
        assertEquals(PushResult.Failed("APNs answered HTTP 403 ExpiredProviderToken"), apple.send())
        apple.clock.now += 19 * MINUTE_MS
        assertEquals(PushResult.Failed("APNs answered HTTP 403 ExpiredProviderToken"), apple.send())
        assertEquals(1, apple.requests.map { it.providerToken }.distinct().size)
        assertEquals(2, apple.requests.size)
    }

    @Test
    fun `a caller refused with a token already replaced gets the new one`() = runBlocking {
        val clock = MutableClock()
        val token = ApnsProviderToken(settings(), clock)
        val old = token.current()
        clock.now += 30 * MINUTE_MS
        val new = token.replacing(old)
        assertNotEquals(old, new)
        // A second push refused with the old token: the new one is a minute old, and is used, not made again.
        clock.now += 1 * MINUTE_MS
        assertEquals(new, token.replacing(old))
        assertNull(token.replacing(checkNotNull(new)))
    }

    @Test
    fun `it sends to iphones only`() {
        val sender = FakeApple().sender
        assertEquals(listOf(true, false, false), listOf("ios", "android", "web").map(sender::sends))
    }

    @Test
    fun `the check passes when apple refuses only the made-up device token`() {
        val apple = FakeApple(refusal(HttpStatusCode.BadRequest, "BadDeviceToken"))
        assertNull(runBlocking { apple.sender.check() })
        val request = apple.requests.single()
        assertEquals("$PRODUCTION/3/device/${"0".repeat(64)}", request.url)
        assertEquals(TOPIC, request.headers["apns-topic"])
        assertEquals(true, readJwt(request.providerToken).third)

        val wrongTeam = FakeApple(refusal(HttpStatusCode.Forbidden, "InvalidProviderToken"))
        assertEquals("APNs answered HTTP 403 InvalidProviderToken", runBlocking { wrongTeam.sender.check() })
        assertEquals("APNs answered HTTP 400 TopicDisallowed", runBlocking { FakeApple(refusal(HttpStatusCode.BadRequest, "TopicDisallowed")).sender.check() })
        assertEquals("APNs answered HTTP 200", runBlocking { FakeApple().sender.check() })
    }

    @Test
    fun `apns is on with all four settings and off with none`() = withTempDir("whsp-apns-") { dir ->
        assertNull(ServerConfig.apnsSettings(null, null, null, null))

        val key = Path(dir, "AuthKey.p8").also { file -> SystemFileSystem.sink(file).buffered().use { it.writeString(teamKeyPem) } }.toString()
        val settings = checkNotNull(ServerConfig.apnsSettings(key, KEY_ID, TEAM_ID, TOPIC))
        assertEquals(listOf(KEY_ID, TEAM_ID, TOPIC), listOf(settings.keyId, settings.teamId, settings.topic))
        assertEquals("ApnsSettings(topic $TOPIC)", settings.toString())

        val partial = listOf(
            listOf(null, KEY_ID, TEAM_ID, TOPIC),
            listOf(key, null, TEAM_ID, TOPIC),
            listOf(key, KEY_ID, null, TOPIC),
            listOf(key, KEY_ID, TEAM_ID, null),
            listOf(null, null, null, TOPIC),
        )
        partial.forEach { given ->
            val refused = assertFailsWith<IllegalArgumentException> { ServerConfig.apnsSettings(given[0], given[1], given[2], given[3]) }
            assertEquals("Set all of WHSP_APNS_KEY, WHSP_APNS_KEY_ID, WHSP_APNS_TEAM_ID and WHSP_APNS_TOPIC, or none", refused.message)
        }
    }

    @Test
    fun `an apns key that can't be read or settings that aren't apple's stop the server`() = withTempDir<Unit>("whsp-apns-") { dir ->
        val key = Path(dir, "AuthKey.p8").also { file -> SystemFileSystem.sink(file).buffered().use { it.writeString(teamKeyPem) } }.toString()
        assertFailsWith<IllegalArgumentException> { ServerConfig.apnsSettings(Path(dir, "missing.p8").toString(), KEY_ID, TEAM_ID, TOPIC) }

        val notAKey = Path(dir, "notes.p8").also { file -> SystemFileSystem.sink(file).buffered().use { it.writeString("not a key") } }.toString()
        val refused = assertFailsWith<IllegalArgumentException> { ServerConfig.apnsSettings(notAKey, KEY_ID, TEAM_ID, TOPIC) }
        assertTrue(refused.message.orEmpty().startsWith("WHSP_APNS_KEY is not a P-256 private key"), refused.message)
        assertFalse("not a key" in refused.message.orEmpty())

        assertFailsWith<IllegalArgumentException> { ServerConfig.apnsSettings(key, "abc123defg", TEAM_ID, TOPIC) }
        assertFailsWith<IllegalArgumentException> { ServerConfig.apnsSettings(key, KEY_ID, "TEAM", TOPIC) }
        assertFailsWith<IllegalArgumentException> { ServerConfig.apnsSettings(key, KEY_ID, TEAM_ID, "dev.whsp.app\r\nx: y") }
        assertFailsWith<IllegalArgumentException> { ServerConfig.apnsSettings(key, KEY_ID, TEAM_ID, "dev whsp app") }
    }
}
