package dev.whsp.server

import dev.whsp.core.AccountDeviceList
import dev.whsp.core.AuthSessionResponse
import dev.whsp.core.DeleteAccountRequest
import dev.whsp.core.DeviceRegistration
import dev.whsp.core.RelayError
import dev.whsp.core.WebPushKeys
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspCrypto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

// Devices that get wake-ups (docs/PROTOCOL.md §4, Devices): registered by a session, removed with it, one row per push token.

/** An account signed up here: its id, its token, and what signing in again takes. */
private class Signed(val accountId: String, val token: String, val account: TestAccount)

private suspend fun HttpClient.signUp(email: String): Signed {
    val account = testAccount(email)
    val session = post("/v1/auth/signup") {
        json()
        setBody(account.request)
    }.body<AuthSessionResponse>()
    return Signed(session.accountId, session.token, account)
}

private suspend fun HttpClient.registerDevice(
    token: String,
    deviceId: String,
    pushToken: String,
    mutedTopicIds: List<String> = emptyList(),
    platform: String = "android",
    webPushKeys: WebPushKeys? = null,
    pushKeys: WebPushKeys? = null,
    apnsEnvironment: String? = null,
    sealedName: String? = null,
): HttpResponse = put("/v1/account/devices/$deviceId") {
    bearer(token)
    json()
    setBody(DeviceRegistration(platform, pushToken, sealedName, mutedTopicIds, webPushKeys, pushKeys, apnsEnvironment))
}

private suspend fun HttpClient.devicesOf(token: String): HttpResponse = get("/v1/account/devices") { bearer(token) }

/** An iPhone's registration: its APNs token as hex, the keys it made and the service its build's token belongs to. */
private suspend fun HttpClient.registerIphone(
    token: String,
    pushToken: String = APNS_TOKEN,
    pushKeys: WebPushKeys? = browserKeys(),
    apnsEnvironment: String? = "production",
    webPushKeys: WebPushKeys? = null,
): HttpResponse =
    registerDevice(token, "iphone-0001", pushToken, platform = "ios", webPushKeys = webPushKeys, pushKeys = pushKeys, apnsEnvironment = apnsEnvironment)

/** An APNs device token as a phone has it: 32 bytes, in lower-case hex. */
private val APNS_TOKEN = "0123456789abcdef".repeat(4)

private const val ENDPOINT = "https://fcm.googleapis.com/fcm/send/abc123"

private suspend fun HttpClient.assertRegistered(token: String, deviceId: String, pushToken: String, status: HttpStatusCode = HttpStatusCode.Created) {
    val response = registerDevice(token, deviceId, pushToken)
    assertEquals(status, response.status, response.bodyAsText())
}

/** The push tokens of [accountId]'s devices, sorted. */
private fun WhspServices.tokensOf(accountId: String): List<String> = devices.targets(accountId).map { it.pushToken }.sorted()

class DevicesTest {
    @Test
    fun `a device registers once and registering it again replaces what it said`() = withServer { services, client ->
        val ada = client.signUp("ada@example.com")
        val muted = WhspCrypto.generateTopicKeyPair().topicId
        assertEquals(HttpStatusCode.Created, client.registerDevice(ada.token, "install-0001", "push-a", listOf(muted, muted)).status)
        assertEquals(setOf(muted), services.devices.targets(ada.accountId).single().mutedTopicIds)

        assertEquals(HttpStatusCode.NoContent, client.registerDevice(ada.token, "install-0001", "push-a").status)
        val device = services.devices.targets(ada.accountId).single()
        assertEquals("push-a", device.pushToken)
        assertEquals(emptySet(), device.mutedTopicIds)
    }

    @Test
    fun `re-registering with a new token replaces the old one`() = withServer { services, client ->
        val ada = client.signUp("ada@example.com")
        client.assertRegistered(ada.token, "install-0001", "push-old")
        client.assertRegistered(ada.token, "install-0001", "push-new", HttpStatusCode.NoContent)
        assertEquals(listOf("push-new"), services.tokensOf(ada.accountId))
    }

    @Test
    fun `signing out removes the session's device and no other`() = withServer { services, client ->
        val ada = client.signUp("ada@example.com")
        val phone = client.logIn(ada.account)
        client.assertRegistered(ada.token, "install-0001", "push-web")
        client.assertRegistered(phone, "install-0002", "push-phone")

        assertEquals(HttpStatusCode.NoContent, client.post("/v1/auth/logout") { bearer(ada.token) }.status)
        assertEquals(listOf("push-phone"), services.tokensOf(ada.accountId))
    }

    @Test
    fun `revoking a session removes its device`() = withServer { services, client ->
        val ada = client.signUp("ada@example.com")
        client.assertRegistered(client.logIn(ada.account), "install-0001", "push-phone")
        // Recovery revokes every session of the account from wherever it's done.
        val recovered = client.recover(ada.account)
        assertEquals(emptyList(), services.tokensOf(ada.accountId))
        client.assertRegistered(recovered, "install-0001", "push-phone")
    }

    @Test
    fun `deleting the account removes all its devices`() = withServer { services, client ->
        val ada = client.signUp("ada@example.com")
        val grace = client.signUp("grace@example.com")
        client.assertRegistered(ada.token, "install-0001", "push-1")
        client.assertRegistered(client.logIn(ada.account), "install-0002", "push-2")
        client.assertRegistered(grace.token, "install-0003", "push-3")

        val keys = WhspAccountCrypto.deriveMasterKeys(ada.account.request.email, ada.account.password, TEST_ITERATIONS)
        val deleted = client.delete("/v1/account") {
            bearer(ada.token)
            json()
            setBody(DeleteAccountRequest(keys.authKey))
        }
        assertEquals(HttpStatusCode.NoContent, deleted.status)
        assertEquals(listOf(listOf("1")), services.database.query("SELECT count(*) FROM device"))
        assertEquals(listOf("push-3"), services.tokensOf(grace.accountId))
    }

    @Test
    fun `a token moving to another account leaves the first without it`() = withServer { services, client ->
        val ada = client.signUp("ada@example.com")
        val grace = client.signUp("grace@example.com")
        client.assertRegistered(ada.token, "install-0001", "push-shared")
        client.assertRegistered(grace.token, "install-0001", "push-shared")
        assertEquals(emptyList(), services.tokensOf(ada.accountId))
        assertEquals(listOf("push-shared"), services.tokensOf(grace.accountId))

        // Within one account too: a new install with the old one's token takes it.
        client.assertRegistered(grace.token, "install-0002", "push-shared")
        assertEquals(listOf("install-0002"), services.devices.targets(grace.accountId).map { it.deviceId })
    }

    @Test
    fun `nobody can register or delete against another account`() = withServer { services, client ->
        val ada = client.signUp("ada@example.com")
        val grace = client.signUp("grace@example.com")
        client.assertRegistered(ada.token, "install-0001", "push-ada")

        client.delete("/v1/account/devices/install-0001") { bearer(grace.token) }.assertError(HttpStatusCode.NotFound, "not_found")
        // The same device id from another account is that account's own device, not Ada's.
        client.assertRegistered(grace.token, "install-0001", "push-grace")
        assertEquals(listOf("push-ada"), services.tokensOf(ada.accountId))
        assertEquals(listOf("push-grace"), services.tokensOf(grace.accountId))

        client.registerDevice("whsp_tok_made-up", "install-0001", "push-x").assertError(HttpStatusCode.Unauthorized, "invalid_token")
        client.delete("/v1/account/devices/install-0001").assertError(HttpStatusCode.Unauthorized, "invalid_token")

        assertEquals(HttpStatusCode.NoContent, client.delete("/v1/account/devices/install-0001") { bearer(ada.token) }.status)
        assertEquals(emptyList(), services.tokensOf(ada.accountId))
        client.delete("/v1/account/devices/install-0001") { bearer(ada.token) }.assertError(HttpStatusCode.NotFound, "not_found")
    }

    @Test
    fun `a registration that isn't usable is refused`() = withServer { _, client ->
        val ada = client.signUp("ada@example.com")
        client.registerDevice(ada.token, "short", "push-a").assertError(HttpStatusCode.BadRequest, "bad_device")
        client.registerDevice(ada.token, "install-0001", "push-a", platform = "windows").assertError(HttpStatusCode.BadRequest, "bad_device")
        client.registerDevice(ada.token, "install-0001", "").assertError(HttpStatusCode.BadRequest, "bad_device")
        client.registerDevice(ada.token, "install-0001", "push a").assertError(HttpStatusCode.BadRequest, "bad_device")
        client.registerDevice(ada.token, "install-0001", "push-a", listOf("not-a-topic")).assertError(HttpStatusCode.BadRequest, "bad_topic_id")
        val tooMany = List(101) { WhspCrypto.generateTopicKeyPair().topicId }
        client.registerDevice(ada.token, "install-0001", "push-a", tooMany).assertError(HttpStatusCode.BadRequest, "bad_request")
        client.delete("/v1/account/devices/bad%20id") { bearer(ada.token) }.assertError(HttpStatusCode.BadRequest, "bad_device")
    }

    @Test
    fun `a browser registers with its subscription's keys`() = withServer { services, client ->
        val ada = client.signUp("ada@example.com")
        val keys = browserKeys()
        val firefox = "https://updates.push.services.mozilla.com/wpush/v2/abc"
        assertEquals(HttpStatusCode.Created, client.registerDevice(ada.token, "browser-0001", firefox, platform = "web", webPushKeys = keys).status)
        assertEquals(HttpStatusCode.Created, client.registerDevice(ada.token, "browser-0002", ENDPOINT, platform = "web", webPushKeys = browserKeys()).status)
        val target = services.devices.targets(ada.accountId).single { it.deviceId == "browser-0001" }
        assertEquals(Triple("web", firefox, keys), Triple(target.platform, target.pushToken, target.pushKeys))
    }

    @Test
    fun `a browser's endpoint must be https on a known push service`() = withServer { _, client ->
        val ada = client.signUp("ada@example.com")
        val refused = listOf(
            "http://fcm.googleapis.com/fcm/send/abc",
            "https://192.168.1.20/push",
            "https://localhost/push",
            "https://push.example.com/fcm.googleapis.com",
            "https://fcm.googleapis.com.example.com/x",
            "https://user@fcm.googleapis.com/x",
            "https://fcm.googleapis.com:8443/x",
            "not a url",
        )
        refused.forEach { endpoint ->
            client.registerDevice(ada.token, "browser-0001", endpoint, platform = "web", webPushKeys = browserKeys())
                .assertError(HttpStatusCode.BadRequest, "bad_device")
        }
        assertEquals(
            HttpStatusCode.Created,
            client.registerDevice(
                ada.token,
                "browser-0001",
                "https://wns2-db5p.notify.windows.com/w/?token=x",
                platform = "web",
                webPushKeys = browserKeys(),
            ).status,
        )
    }

    @Test
    fun `a browser's keys must be usable and only a browser has them`() = withServer { _, client ->
        val ada = client.signUp("ada@example.com")
        val good = browserKeys()
        val bad = listOf(
            null,
            good.copy(p256dh = base64Url.encode(ByteArray(65).also { it[0] = 4 })),
            good.copy(p256dh = "not base64!"),
            good.copy(auth = base64Url.encode(ByteArray(8))),
        )
        bad.forEach { keys ->
            client.registerDevice(
                ada.token,
                "browser-0001",
                ENDPOINT,
                platform = "web",
                webPushKeys = keys,
            ).assertError(HttpStatusCode.BadRequest, "bad_device")
        }
        client.registerDevice(ada.token, "install-0001", "push-a", webPushKeys = good).assertError(HttpStatusCode.BadRequest, "bad_device")
    }

    @Test
    fun `an iphone registers with its push keys and its apns environment`() = withServer { services, client ->
        val ada = client.signUp("ada@example.com")
        val keys = browserKeys()
        assertEquals(HttpStatusCode.Created, client.registerIphone(ada.token, pushKeys = keys, apnsEnvironment = "development").status)
        val target = services.devices.targets(ada.accountId).single()
        assertEquals(listOf("ios", APNS_TOKEN, keys, "development"), listOf(target.platform, target.pushToken, target.pushKeys, target.apnsEnvironment))

        // A token of any length Apple may give: a simulator's is 80 bytes; and the environment follows the build.
        val simulator = "ab".repeat(80)
        assertEquals(HttpStatusCode.NoContent, client.registerIphone(ada.token, simulator, keys).status)
        val again = services.devices.targets(ada.accountId).single()
        assertEquals(simulator to "production", again.pushToken to again.apnsEnvironment)
        assertEquals(HttpStatusCode.NoContent, client.registerIphone(ada.token, "0a".repeat(16)).status)
        assertEquals(HttpStatusCode.NoContent, client.registerIphone(ada.token, "0a".repeat(200)).status)
    }

    @Test
    fun `an iphone's token must be lower-case hex of 16 to 200 bytes`() = withServer { _, client ->
        val ada = client.signUp("ada@example.com")
        val refused = listOf(
            APNS_TOKEN.uppercase(),
            APNS_TOKEN.dropLast(1),
            "0a".repeat(15),
            "0a".repeat(201),
            "g".repeat(64),
            "push-a",
            "$APNS_TOKEN/../x",
        )
        refused.forEach { client.registerIphone(ada.token, it).assertError(HttpStatusCode.BadRequest, "bad_device") }
    }

    @Test
    fun `an iphone's keys and environment are required and must be usable`() = withServer { _, client ->
        val ada = client.signUp("ada@example.com")
        val good = browserKeys()
        val badKeys = listOf(
            null,
            good.copy(p256dh = base64Url.encode(ByteArray(65).also { it[0] = 4 })),
            good.copy(p256dh = "not base64!"),
            good.copy(auth = base64Url.encode(ByteArray(8))),
        )
        badKeys.forEach { client.registerIphone(ada.token, pushKeys = it).assertError(HttpStatusCode.BadRequest, "bad_device") }
        listOf(null, "sandbox", "Production", "").forEach {
            client.registerIphone(ada.token, apnsEnvironment = it).assertError(HttpStatusCode.BadRequest, "bad_device")
        }
    }

    @Test
    fun `each platform's fields are refused with another platform`() = withServer { services, client ->
        val ada = client.signUp("ada@example.com")
        val keys = browserKeys()
        client.registerIphone(ada.token, webPushKeys = keys).assertError(HttpStatusCode.BadRequest, "bad_request")
        client.registerIphone(ada.token, pushKeys = null, webPushKeys = keys).assertError(HttpStatusCode.BadRequest, "bad_request")
        client.registerDevice(ada.token, "install-0001", "push-a", pushKeys = keys).assertError(HttpStatusCode.BadRequest, "bad_request")
        client.registerDevice(ada.token, "install-0001", "push-a", apnsEnvironment = "production").assertError(HttpStatusCode.BadRequest, "bad_request")
        client.registerDevice(ada.token, "browser-0001", ENDPOINT, platform = "web", webPushKeys = keys, pushKeys = keys)
            .assertError(HttpStatusCode.BadRequest, "bad_request")
        client.registerDevice(ada.token, "browser-0001", ENDPOINT, platform = "web", webPushKeys = keys, apnsEnvironment = "development")
            .assertError(HttpStatusCode.BadRequest, "bad_request")
        assertEquals(emptyList(), services.devices.targets(ada.accountId))
    }

    @Test
    fun `a device registered again as another platform keeps nothing of the iphone's`() = withServer { services, client ->
        val ada = client.signUp("ada@example.com")
        assertEquals(HttpStatusCode.Created, client.registerIphone(ada.token).status)
        assertEquals(HttpStatusCode.NoContent, client.registerDevice(ada.token, "iphone-0001", "push-a").status)
        val target = services.devices.targets(ada.accountId).single()
        assertEquals(listOf("android", null, null), listOf(target.platform, target.pushKeys, target.apnsEnvironment))
    }

    @Test
    fun `an account holds at most twenty devices`() = withServer { _, client ->
        val ada = client.signUp("ada@example.com")
        repeat(DeviceStore.MAX_DEVICES_PER_ACCOUNT) { client.assertRegistered(ada.token, "install-$it-000", "push-$it") }
        client.registerDevice(ada.token, "install-new-000", "push-new").assertError(HttpStatusCode.Forbidden, "device_limit")
        // One already there still registers again.
        client.assertRegistered(ada.token, "install-0-000", "push-0-again", HttpStatusCode.NoContent)
    }

    @Test
    fun `an operator lowers the device cap and the refusal names it`() = withServer(ServerConfig(maxDevices = 3)) { _, client ->
        val ada = client.signUp("ada@example.com")
        repeat(3) { client.assertRegistered(ada.token, "install-$it-000", "push-$it") }
        val refused = client.registerDevice(ada.token, "install-new-000", "push-new")
        refused.assertError(HttpStatusCode.Forbidden, "device_limit")
        assertEquals(3, refused.body<RelayError>().limit)
        client.assertRegistered(ada.token, "install-2-000", "push-2-again", HttpStatusCode.NoContent)
    }

    @Test
    fun `a device not registered again for 60 days is pruned`() {
        val clock = MutableClock()
        withServer(clock = clock) { services, client ->
            val ada = client.signUp("ada@example.com")
            client.assertRegistered(ada.token, "install-0001", "push-old")
            client.assertRegistered(ada.token, "install-0002", "push-kept")
            clock.now += 59L * 24 * 60 * 60 * 1000
            client.assertRegistered(ada.token, "install-0002", "push-kept", HttpStatusCode.NoContent)
            services.reap()
            assertEquals(listOf("push-kept", "push-old"), services.tokensOf(ada.accountId))

            clock.now += 2L * 24 * 60 * 60 * 1000
            services.reap()
            assertEquals(listOf("push-kept"), services.tokensOf(ada.accountId))
        }
    }

    @Test
    fun `the account's devices are listed with their sealed names and never a push token`() {
        val clock = MutableClock()
        withServer(clock = clock) { _, client ->
            val ada = client.signUp("ada@example.com")
            val grace = client.signUp("grace@example.com")
            val vaultDataKey = WhspAccountCrypto.generateVaultDataKey()
            val sealed = WhspAccountCrypto.sealDeviceName(vaultDataKey, "install-0001", "Pixel 9")
            assertEquals(HttpStatusCode.Created, client.registerDevice(ada.token, "install-0001", "push-old", sealedName = sealed).status)
            clock.now += 1_000
            client.assertRegistered(client.logIn(ada.account), "install-0002", "push-new")
            client.assertRegistered(grace.token, "install-0003", "push-grace")

            val response = client.devicesOf(ada.token)
            assertEquals(HttpStatusCode.OK, response.status)
            assertFalse(response.bodyAsText().contains("push-"), "no push token in the list")
            val list = response.body<AccountDeviceList>()
            assertEquals(20, list.maxDeviceCount)
            assertEquals(listOf("install-0002", "install-0001"), list.devices.map { it.id }, "most recently active first")
            val named = list.devices.last()
            assertEquals("Pixel 9", WhspAccountCrypto.openDeviceName(vaultDataKey, named.id, named.sealedName.orEmpty()))
            assertNull(list.devices.first().sealedName)
            assertEquals(named.registeredAtMs + DeviceStore.STALE_AFTER_MS, named.expiresAtMs)
            client.get("/v1/account/devices").assertError(HttpStatusCode.Unauthorized, "invalid_token")
        }
    }

    @Test
    fun `removing another device signs it out and removing its own only unregisters it`() = withServer { services, client ->
        val ada = client.signUp("ada@example.com")
        val phone = client.logIn(ada.account)
        client.assertRegistered(ada.token, "install-0001", "push-browser")
        client.assertRegistered(phone, "install-0002", "push-phone")

        assertEquals(HttpStatusCode.NoContent, client.delete("/v1/account/devices/install-0002") { bearer(ada.token) }.status)
        client.devicesOf(phone).assertError(HttpStatusCode.Unauthorized, "invalid_token")
        assertEquals(listOf("push-browser"), services.tokensOf(ada.accountId))

        assertEquals(HttpStatusCode.NoContent, client.delete("/v1/account/devices/install-0001") { bearer(ada.token) }.status)
        assertEquals(HttpStatusCode.OK, client.devicesOf(ada.token).status, "its own device removed, the session stays")
        assertEquals(emptyList(), services.tokensOf(ada.accountId))
    }

    @Test
    fun `a sealed name that isn't one is refused and a plain name is never stored`() = withServer { services, client ->
        val ada = client.signUp("ada@example.com")
        listOf("not base64!", "AAAA", "A".repeat(440)).forEach {
            client.registerDevice(ada.token, "install-0001", "push-a", sealedName = it).assertError(HttpStatusCode.BadRequest, "bad_device")
        }
        val older = client.put("/v1/account/devices/install-0001") {
            bearer(ada.token)
            json()
            setBody("""{"platform":"android","push_token":"push-a","name":"Pixel 9"}""")
        }
        assertEquals(HttpStatusCode.Created, older.status, older.bodyAsText())
        assertNull(client.devicesOf(ada.token).body<AccountDeviceList>().devices.single().sealedName)
        assertEquals(listOf(listOf("0")), services.database.query("SELECT count(*) FROM device WHERE sealed_name IS NOT NULL"))
    }

    @Test
    fun `a server with no device cap takes any number and says so`() = withServer(ServerConfig(maxDevices = null)) { _, client ->
        val ada = client.signUp("ada@example.com")
        repeat(DeviceStore.MAX_DEVICES_PER_ACCOUNT + 5) { client.assertRegistered(ada.token, "install-$it-000", "push-$it") }
        assertNull(client.devicesOf(ada.token).body<AccountDeviceList>().maxDeviceCount)
    }

    @Test
    fun `device routes have their own rate limit`() = withServer { _, client ->
        val ada = client.signUp("ada@example.com")
        repeat(RateLimit.DEVICES.requests) { client.registerDevice(ada.token, "install-0001", "push-a") }
        client.registerDevice(ada.token, "install-0001", "push-a").assertError(HttpStatusCode.TooManyRequests, "rate_limited")
        client.delete("/v1/account/devices/install-0001") { bearer(ada.token) }.assertError(HttpStatusCode.TooManyRequests, "rate_limited")
    }
}
