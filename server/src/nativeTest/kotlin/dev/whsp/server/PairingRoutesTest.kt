package dev.whsp.server

import dev.whsp.core.AccountMeResponse
import dev.whsp.core.AuthSessionResponse
import dev.whsp.core.DeviceBundlePayload
import dev.whsp.core.DeviceMintTokenRequest
import dev.whsp.core.DeviceMintTokenResponse
import dev.whsp.core.DevicePairApproveRequest
import dev.whsp.core.DevicePairLookupResponse
import dev.whsp.core.DevicePairPollResponse
import dev.whsp.core.DevicePairStartRequest
import dev.whsp.core.DevicePairStartResponse
import dev.whsp.core.WhspAccountCrypto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PairingRoutesTest {
    private suspend fun signUp(client: HttpClient, account: TestAccount): AuthSessionResponse = client.post("/v1/auth/signup") {
        json()
        setBody(account.request)
    }.body()

    @Test
    fun `a cli signs in through browser approval and collects its bundle once`() = withServer { _, client ->
        val account = testAccount()
        val web = signUp(client, account)

        // CLI: ephemeral keypair, start, print the URL, poll. An older CLI also sends its name, which the server drops.
        val cliKeys = WhspAccountCrypto.generatePairingKeyPair()
        val start = client.post("/v1/auth/device/start") {
            setBody(TextContent("""{"cli_public_key":"${cliKeys.publicKey}","device_name":"laptop"}""", ContentType.Application.Json))
        }
        assertEquals(HttpStatusCode.Created, start.status)
        val started = start.body<DevicePairStartResponse>()
        assertTrue(Regex("[A-Z2-9]{4}-[A-Z2-9]{4}").matches(started.userCode))
        val pollUrl = "/v1/auth/device/poll?pairing_id=${started.pairingId}&code=${started.userCode}"
        assertEquals("pending", client.get(pollUrl).body<DevicePairPollResponse>().status)

        // Browser: lookup needs a session, and shows the key the CLI printed (MITM check against #pub=).
        client.get("/v1/auth/device/lookup?code=${started.userCode}").assertError(HttpStatusCode.Unauthorized, "invalid_token")
        val looked = client.get("/v1/auth/device/lookup?code=${started.userCode.lowercase().replace("-", "")}") {
            bearer(web.token)
        }
        assertFalse("laptop" in looked.bodyAsText(), "the server keeps no device name")
        val lookup = looked.body<DevicePairLookupResponse>()
        assertEquals(cliKeys.publicKey, lookup.cliPublicKey)
        assertEquals("pending", lookup.status)

        val minted = client.post("/v1/auth/device/mint-token") {
            json()
            bearer(web.token)
            setBody(DeviceMintTokenRequest(started.userCode))
        }.body<DeviceMintTokenResponse>()
        val again = client.post("/v1/auth/device/mint-token") {
            json()
            bearer(web.token)
            setBody(DeviceMintTokenRequest(started.userCode))
        }
        again.assertError(HttpStatusCode.Conflict, "pairing_taken")
        assertEquals("pending", client.get(pollUrl).body<DevicePairPollResponse>().status)

        val bundle = DeviceBundlePayload(
            accountId = web.accountId,
            email = web.email,
            token = minted.cliSessionToken,
            vaultDataKey = WhspAccountCrypto.encodeKeyBase64Url(account.vaultDataKey),
        )
        val sealed = WhspAccountCrypto.sealDeviceBundle(minted.cliPublicKey, started.userCode, bundle)
        val approve = client.post("/v1/auth/device/approve") {
            json()
            bearer(web.token)
            setBody(DevicePairApproveRequest(started.userCode, sealed))
        }
        assertEquals(HttpStatusCode.NoContent, approve.status)

        // CLI: takes the bundle exactly once, opens it locally, and its token works.
        val polled = client.get(pollUrl).body<DevicePairPollResponse>()
        assertEquals("approved", polled.status)
        val opened = WhspAccountCrypto.openDeviceBundle(cliKeys.privateKey, started.userCode, assertNotNull(polled.sealedBundle))
        assertEquals(bundle, opened)
        client.get(pollUrl).assertError(HttpStatusCode.NotFound, "not_found")
        val me = client.get("/v1/auth/me") { bearer(opened.token) }.body<AccountMeResponse>()
        assertEquals(web.accountId, me.accountId)
    }

    @Test
    fun `another account cannot approve a pairing and a wrong code cannot poll it`() = withServer { _, client ->
        val alice = signUp(client, testAccount())
        val mallory = signUp(client, testAccount(email = "mallory@example.com"))
        val cliKeys = WhspAccountCrypto.generatePairingKeyPair()
        val started = client.post("/v1/auth/device/start") {
            json()
            setBody(DevicePairStartRequest(cliKeys.publicKey))
        }.body<DevicePairStartResponse>()
        val sealed = "AQBB" + "A".repeat(200)

        val early = client.post("/v1/auth/device/approve") {
            json()
            bearer(alice.token)
            setBody(DevicePairApproveRequest(started.userCode, sealed))
        }
        early.assertError(HttpStatusCode.Conflict, "pairing_not_minted")
        client.post("/v1/auth/device/mint-token") {
            json()
            bearer(alice.token)
            setBody(DeviceMintTokenRequest(started.userCode))
        }
        val hijack = client.post("/v1/auth/device/approve") {
            json()
            bearer(mallory.token)
            setBody(DevicePairApproveRequest(started.userCode, sealed))
        }
        hijack.assertError(HttpStatusCode.Conflict, "pairing_taken")
        client.get("/v1/auth/device/poll?pairing_id=${started.pairingId}&code=ZZZZ-ZZZZ").assertError(HttpStatusCode.NotFound, "not_found")

        val badKey = client.post("/v1/auth/device/start") {
            json()
            setBody(DevicePairStartRequest("whsp_pair_pub_AAAA"))
        }
        badKey.assertError(HttpStatusCode.BadRequest, "bad_key")
    }

    @Test
    fun `an expired pairing revokes the cli token it never delivered`() {
        val clock = MutableClock()
        withServer(clock = clock) { services, client ->
            val web = signUp(client, testAccount())
            val cliKeys = WhspAccountCrypto.generatePairingKeyPair()
            val started = client.post("/v1/auth/device/start") {
                json()
                setBody(DevicePairStartRequest(cliKeys.publicKey))
            }.body<DevicePairStartResponse>()
            val minted = client.post("/v1/auth/device/mint-token") {
                json()
                bearer(web.token)
                setBody(DeviceMintTokenRequest(started.userCode))
            }.body<DeviceMintTokenResponse>()
            assertEquals(HttpStatusCode.OK, client.get("/v1/auth/me") { bearer(minted.cliSessionToken) }.status)

            clock.now += PairingService.PAIRING_TTL_MS + 1
            services.reap()
            client.get("/v1/auth/me") { bearer(minted.cliSessionToken) }.assertError(HttpStatusCode.Unauthorized, "invalid_token")
            assertEquals(HttpStatusCode.OK, client.get("/v1/auth/me") { bearer(web.token) }.status)
            client.get("/v1/auth/device/lookup?code=${started.userCode}") { bearer(web.token) }.assertError(HttpStatusCode.NotFound, "not_found")
        }
    }
}
