package dev.whsp.server

import dev.whyoleg.cryptography.BinarySize.Companion.bits
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.RSA
import dev.whyoleg.cryptography.algorithms.SHA256
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.http.parseUrlEncodedParameters
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// RS256 on the server's own crypto provider (Apple's on macOS, OpenSSL 3 on Linux), with a key each test makes, and the access token
// a service account's signed JWT is exchanged for, against a stand-in for Google's token endpoint.

private val rsa = CryptographyProvider.Default.get(RSA.PKCS1)
private val b64url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

private fun newKeyPair(): RSA.PKCS1.KeyPair = rsa.keyPairGenerator(2048.bits, SHA256).generateKeyBlocking()

private fun RSA.PKCS1.KeyPair.pkcs8Pem(): String = privateKey.encodeToByteArrayBlocking(RSA.PrivateKey.Format.PEM.Generic).decodeToString()

private fun RSA.PKCS1.KeyPair.verifies(data: ByteArray, signature: ByteArray): Boolean =
    publicKey.signatureVerifier().tryVerifySignatureBlocking(data, signature)

private fun account(keys: RSA.PKCS1.KeyPair) = ServiceAccount(
    projectId = "acme-push",
    privateKeyId = "key-1",
    privateKey = keys.pkcs8Pem(),
    clientEmail = "sender@acme-push.example.com",
    tokenUri = "https://oauth.example.com/token",
)

private fun part(jwt: String, index: Int): JsonObject = Json.parseToJsonElement(b64url.decode(jwt.split('.')[index]).decodeToString()).jsonObject

/** A token endpoint that hands out `token-1`, `token-2` and so on, each for an hour, and keeps the forms it was sent. */
private class TokenEndpoint(val status: HttpStatusCode = HttpStatusCode.OK) {
    val forms = mutableListOf<Map<String, String>>()
    val client = HttpClient(
        MockEngine { request ->
            val body = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
            forms += body.parseUrlEncodedParameters().entries().associate { it.key to it.value.single() }
            respond(
                """{"access_token":"token-${forms.size}","expires_in":3599,"token_type":"Bearer"}""",
                status,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        },
    )
}

class GoogleAuthTest {
    @Test
    fun `rs256 signs with a pkcs8 pem key and the public key verifies it`() {
        val keys = newKeyPair()
        val data = "header.claims".encodeToByteArray()
        val signature = Rs256Signer(keys.pkcs8Pem()).sign(data)
        assertEquals(256, signature.size)
        assertTrue(keys.verifies(data, signature))
        assertFalse(keys.verifies("header.other".encodeToByteArray(), signature))
    }

    @Test
    fun `rs256 signatures are deterministic`() {
        val keys = newKeyPair()
        val signer = Rs256Signer(keys.pkcs8Pem())
        val data = "same input".encodeToByteArray()
        assertTrue(signer.sign(data).contentEquals(signer.sign(data)))
    }

    @Test
    fun `a key that isn't pkcs8 is refused without quoting it`() {
        val e = assertFailsWith<IllegalArgumentException> { Rs256Signer("-----BEGIN PRIVATE KEY-----\nbm90IGEga2V5\n-----END PRIVATE KEY-----\n") }
        assertFalse("bm90IGEga2V5" in e.message.orEmpty())
    }

    @Test
    fun `the service account jwt names the account the audience and the scope for an hour`() {
        val keys = newKeyPair()
        val jwt = serviceAccountJwt(account(keys), Rs256Signer(keys.pkcs8Pem()), GoogleAuth.FCM_SCOPE, nowMs = 1_800_000_000_123L)
        val (header, claims, signature) = jwt.split('.')
        assertEquals("RS256", part(jwt, 0)["alg"]?.jsonPrimitive?.content)
        assertEquals("key-1", part(jwt, 0)["kid"]?.jsonPrimitive?.content)
        val body = part(jwt, 1)
        assertEquals("sender@acme-push.example.com", body["iss"]?.jsonPrimitive?.content)
        assertEquals("https://oauth.example.com/token", body["aud"]?.jsonPrimitive?.content)
        assertEquals(GoogleAuth.FCM_SCOPE, body["scope"]?.jsonPrimitive?.content)
        assertEquals(1_800_000_000L, body["iat"]?.jsonPrimitive?.long)
        assertEquals(1_800_003_600L, body["exp"]?.jsonPrimitive?.long)
        assertTrue(keys.verifies("$header.$claims".encodeToByteArray(), b64url.decode(signature)))
    }

    @Test
    fun `the access token comes from exchanging a signed jwt and is kept until shortly before it expires`() = runBlocking {
        val keys = newKeyPair()
        val endpoint = TokenEndpoint()
        val clock = MutableClock()
        val auth = GoogleAuth(account(keys), endpoint.client, clock)

        assertEquals("token-1", auth.accessToken())
        val form = endpoint.forms.single()
        assertEquals("urn:ietf:params:oauth:grant-type:jwt-bearer", form["grant_type"])
        val (header, claims, signature) = form.getValue("assertion").split('.')
        assertTrue(keys.verifies("$header.$claims".encodeToByteArray(), b64url.decode(signature)))

        clock.now += 50 * 60_000L
        assertEquals("token-1", auth.accessToken())
        assertEquals(1, endpoint.forms.size)
        clock.now += 5 * 60_000L
        assertEquals("token-2", auth.accessToken())
    }

    @Test
    fun `an invalidated token is exchanged again once`() = runBlocking {
        val endpoint = TokenEndpoint()
        val auth = GoogleAuth(account(newKeyPair()), endpoint.client, MutableClock())
        assertEquals("token-1", auth.accessToken())
        auth.invalidate("token-1")
        assertEquals("token-2", auth.accessToken())
        auth.invalidate("token-1")
        assertEquals("token-2", auth.accessToken())
    }

    @Test
    fun `a refusal from the token endpoint says only its status`() = runBlocking {
        val auth = GoogleAuth(account(newKeyPair()), TokenEndpoint(HttpStatusCode.BadRequest).client, MutableClock())
        val e = assertFailsWith<GoogleAuthException> { auth.accessToken() }
        assertEquals("the token endpoint answered HTTP 400", e.message)
    }

    @Test
    fun `a service account file is read and never printed`() {
        val keys = newKeyPair()
        val text = whspJson.encodeToString(ServiceAccount.serializer(), account(keys))
        val parsed = ServiceAccount.parse(text)
        assertEquals("acme-push", parsed.projectId)
        assertEquals("ServiceAccount(project acme-push)", parsed.toString())
        assertFailsWith<IllegalArgumentException> { ServiceAccount.parse("""{"type":"authorized_user"}""") }
    }
}
