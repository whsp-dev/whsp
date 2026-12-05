package dev.whsp.server

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.forms.submitForm
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.parameters
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Checks the token the browser got from the human-check widget. */
fun interface CaptchaVerifier {
    /** True for a pass; false when missing, made up, reused or expired. Throws 503 when it can't be checked. */
    suspend fun verify(token: String): Boolean
}

/** The client for the server's own HTTPS calls: Darwin on a Mac, curl on Linux (CIO has no TLS on Kotlin/Native). */
expect fun httpClient(configure: HttpClientConfig<*>.() -> Unit = {}): HttpClient

/** Cloudflare Turnstile: Cloudflare says whether [secret] issued the token, once. Tests pass [ask] instead of calling out. */
class TurnstileVerifier(private val secret: String, private val ask: (suspend (secret: String, token: String) -> String)? = null) : CaptchaVerifier {
    private val client by lazy { httpClient { install(HttpTimeout) { requestTimeoutMillis = TIMEOUT_MS } } }

    override suspend fun verify(token: String): Boolean {
        if (token.isBlank() || token.length > MAX_TOKEN_CHARS) return false
        val answer = try {
            val body = ask?.invoke(secret, token) ?: client.submitForm(
                VERIFY_URL,
                parameters {
                    append("secret", secret)
                    append("response", token)
                },
            ).bodyAsText()
            whspJson.decodeFromString<SiteVerify>(body)
        } catch (e: CancellationException) {
            throw e
        } catch (
            // Unreachable, timed out, or an answer that isn't one (curl on Linux throws IllegalStateException for a failed connection):
            // sign-up stays closed with a 503 rather than a 500.
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            throw ApiException(HttpStatusCode.ServiceUnavailable, "captcha_unavailable", "Human check unavailable, try again in a minute", e)
        }
        return answer.success
    }

    @Serializable
    private class SiteVerify(val success: Boolean = false, @SerialName("error-codes") val errorCodes: List<String> = emptyList())

    private companion object {
        const val VERIFY_URL = "https://challenges.cloudflare.com/turnstile/v0/siteverify"
        const val TIMEOUT_MS = 10_000L
        const val MAX_TOKEN_CHARS = 2048
    }
}
