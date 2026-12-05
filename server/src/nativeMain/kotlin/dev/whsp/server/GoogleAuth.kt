package dev.whsp.server

import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.RSA
import dev.whyoleg.cryptography.algorithms.SHA256
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.submitForm
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import io.ktor.http.parameters
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64

/**
 * A Google service account, from the JSON file the Firebase console gives (`WHSP_FCM_CREDENTIALS`): who signs, with which key, and
 * where the signed request is exchanged for an access token. Never logged: [toString] names only the project.
 */
@Serializable
class ServiceAccount(
    @SerialName("project_id") val projectId: String,
    @SerialName("private_key_id") val privateKeyId: String? = null,
    @SerialName("private_key") val privateKey: String,
    @SerialName("client_email") val clientEmail: String,
    @SerialName("token_uri") val tokenUri: String = DEFAULT_TOKEN_URI,
) {
    override fun toString(): String = "ServiceAccount(project $projectId)"

    companion object {
        const val DEFAULT_TOKEN_URI = "https://oauth2.googleapis.com/token"

        /** The file's JSON; a message saying what's wrong, never quoting the file, when it isn't a service account. */
        fun parse(json: String): ServiceAccount {
            val account = try {
                whspJson.decodeFromString<ServiceAccount>(json)
            } catch (_: SerializationException) {
                throw IllegalArgumentException("WHSP_FCM_CREDENTIALS is not a service-account JSON file")
            } catch (_: IllegalArgumentException) {
                throw IllegalArgumentException("WHSP_FCM_CREDENTIALS is not a service-account JSON file")
            }
            require(account.projectId.isNotBlank() && account.clientEmail.isNotBlank()) {
                "WHSP_FCM_CREDENTIALS has no project_id or client_email"
            }
            require(account.tokenUri.startsWith("https://")) { "WHSP_FCM_CREDENTIALS: token_uri is not an https URL" }
            return account
        }
    }
}

/**
 * RS256 (RSASSA-PKCS1-v1_5 with SHA-256), the signature Google's OAuth takes on a service account's JWT. The key is the service
 * account's PKCS#8 PEM (`-----BEGIN PRIVATE KEY-----`).
 */
class Rs256Signer(pkcs8Pem: String) {
    private val key = try {
        CryptographyProvider.Default.get(RSA.PKCS1).privateKeyDecoder(SHA256)
            .decodeFromByteArrayBlocking(RSA.PrivateKey.Format.PEM.Generic, pkcs8Pem.encodeToByteArray())
    } catch (
        // Each provider (Apple's Security framework, OpenSSL) throws its own type for a key it can't read; the message must not quote it.
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        throw IllegalArgumentException("WHSP_FCM_CREDENTIALS: private_key is not a PKCS#8 RSA key (${e::class.simpleName})")
    }
    private val generator = key.signatureGenerator()

    fun sign(data: ByteArray): ByteArray = generator.generateSignatureBlocking(data)
}

/** Base64URL without padding, as a JWT writes each part. */
private val jwtBase64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

/**
 * The signed JWT a service account sends Google's token endpoint (RFC 7523): it asks for [scope] for an hour from [nowMs].
 */
fun serviceAccountJwt(account: ServiceAccount, signer: Rs256Signer, scope: String, nowMs: Long): String {
    val header = buildJsonObject {
        put("alg", "RS256")
        put("typ", "JWT")
        account.privateKeyId?.let { put("kid", it) }
    }
    val issuedAt = nowMs / MS_PER_SECOND
    val claims = buildJsonObject {
        put("iss", account.clientEmail)
        put("scope", scope)
        put("aud", account.tokenUri)
        put("iat", issuedAt)
        put("exp", issuedAt + JWT_LIFETIME_SECONDS)
    }
    val signingInput = jwtBase64.encode(header.toString().encodeToByteArray()) + "." + jwtBase64.encode(claims.toString().encodeToByteArray())
    return signingInput + "." + jwtBase64.encode(signer.sign(signingInput.encodeToByteArray()))
}

/** Google's token endpoint couldn't give an access token: unreachable, or it refused the signed request. */
class GoogleAuthException(message: String) : Exception(message)

/**
 * An OAuth access token for [scope], from [account]'s signed JWT exchanged at its token endpoint over [http]. It is kept until
 * shortly before it expires; [invalidate] drops it (after a `401`), so the next [accessToken] asks again. One exchange at a time:
 * callers that arrive while one runs wait for its token.
 */
class GoogleAuth(
    private val account: ServiceAccount,
    private val http: HttpClient,
    private val clock: Clock = Clock.System,
    private val scope: String = FCM_SCOPE,
) {
    private val signer = Rs256Signer(account.privateKey)
    private val mutex = Mutex()
    private var cached: String? = null
    private var expiresAtMs = 0L

    suspend fun accessToken(): String = mutex.withLock {
        cached?.takeIf { clock.nowMs() < expiresAtMs - REFRESH_MARGIN_MS } ?: exchange()
    }

    /** Forgets [token] if it's still the one kept, so a caller that got a `401` with it gets a new one. */
    suspend fun invalidate(token: String) {
        mutex.withLock { if (cached == token) cached = null }
    }

    private suspend fun exchange(): String {
        val now = clock.nowMs()
        val response = http.submitForm(
            account.tokenUri,
            parameters {
                append("grant_type", JWT_BEARER_GRANT)
                append("assertion", serviceAccountJwt(account, signer, scope, now))
            },
        )
        // The body of a refusal can echo the request; only the status is reported.
        if (!response.status.isSuccess()) throw GoogleAuthException("the token endpoint answered HTTP ${response.status.value}")
        val token = try {
            whspJson.decodeFromString<TokenResponse>(response.bodyAsText())
        } catch (_: SerializationException) {
            throw GoogleAuthException("the token endpoint's answer isn't a token")
        } catch (_: IllegalArgumentException) {
            throw GoogleAuthException("the token endpoint's answer isn't a token")
        }
        cached = token.accessToken
        expiresAtMs = now + token.expiresIn * MS_PER_SECOND
        return token.accessToken
    }

    @Serializable
    private class TokenResponse(@SerialName("access_token") val accessToken: String, @SerialName("expires_in") val expiresIn: Long = DEFAULT_EXPIRES_IN)

    companion object {
        const val FCM_SCOPE = "https://www.googleapis.com/auth/firebase.messaging"
        private const val JWT_BEARER_GRANT = "urn:ietf:params:oauth:grant-type:jwt-bearer"
        private const val DEFAULT_EXPIRES_IN = 3_600L

        /** A token this close to its expiry is replaced before use, so it can't expire on the way. */
        private const val REFRESH_MARGIN_MS = 5 * 60_000L
    }
}

private const val MS_PER_SECOND = 1000L
private const val JWT_LIFETIME_SECONDS = 3_600L
