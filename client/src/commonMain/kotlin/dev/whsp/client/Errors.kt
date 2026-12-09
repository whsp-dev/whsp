package dev.whsp.client

import io.ktor.http.HttpStatusCode

/**
 * The server answered with a refusal: [code] is its stable error code (null when the body wasn't a whsp error), one of [ErrorCode]
 * or a newer one, [message] its sentence, [retryAfterSeconds] its `Retry-After` in seconds, when it sent one (on `429 rate_limited`
 * and `403 daily_limit`), and [limit] the cap a `*_limit` refusal reached, when the server named it. A client acts on [code], never
 * on the sentence, which may change; on a code it doesn't know, on [status].
 */
open class ServerRefusal(val status: Int, val code: String?, message: String, val retryAfterSeconds: Long? = null, val limit: Int? = null) :
    Exception(message)

/**
 * `426 update_required`: this client is older than the server takes for its platform. [minVersion] is the version it needs (null
 * when the refusal came as a socket's close, which carries only the code: `/v1/config`'s `min_versions` has it), [platform] the
 * platform the server read from `Whsp-Client`, and [server] the server that refused it (`https://whsp.dev`). A client stops and asks
 * to be updated, rather than half-working.
 */
class UpdateRequired(message: String, val platform: String? = null, val minVersion: String? = null, val server: String? = null) :
    ServerRefusal(HttpStatusCode.UpgradeRequired.value, ErrorCode.UPDATE_REQUIRED, message)

/** The server couldn't be reached, or the connection failed before it answered, or what answered isn't a whsp server. */
class Unreachable(server: String, reason: String, cause: Throwable? = null) : Exception("can't reach $server: $reason", cause)

/** Why a request failed, in a sentence: each HTTP engine words its errors its own way. */
internal expect fun networkReason(e: Throwable): String?

/**
 * The refusal an account WebSocket closed with `1008` and the error code [code] stands for, with the status the Errors table gives;
 * [server] is the server that closed it.
 */
internal fun socketRefusal(code: String, server: ServerUrl): ServerRefusal {
    val message = "the server closed the connection ($code)"
    if (code == ErrorCode.UPDATE_REQUIRED) return UpdateRequired(message, server = server.http)
    return ServerRefusal(ErrorCode.STATUS[code] ?: HttpStatusCode.BadRequest.value, code, message)
}

/** The stable error codes of docs/PROTOCOL.md (Errors), which [ServerRefusal.code] carries. A newer server may add codes. */
object ErrorCode {
    const val BAD_REQUEST = "bad_request"
    const val BAD_TOPIC_ID = "bad_topic_id"
    const val BAD_VERSION = "bad_version"
    const val BAD_CIPHERTEXT = "bad_ciphertext"
    const val BAD_EMAIL = "bad_email"
    const val BAD_KEY = "bad_key"
    const val BAD_VAULT = "bad_vault"
    const val BAD_BUNDLE = "bad_bundle"
    const val BAD_DEVICE = "bad_device"
    const val BAD_TTL = "bad_ttl"
    const val BAD_PAYLOAD = "bad_payload"
    const val BAD_TEMPLATE = "bad_template"
    const val BAD_WEBHOOK_TOKEN = "bad_webhook_token"
    const val INVALID_TOKEN = "invalid_token"
    const val INVALID_CREDENTIALS = "invalid_credentials"
    const val INVALID_RECOVERY_KEY = "invalid_recovery_key"

    /** Only Stripe's webhook sends it; listed so the table and the client agree. */
    const val INVALID_SIGNATURE = "invalid_signature"
    const val SIGNUP_CLOSED = "signup_closed"
    const val CAPTCHA_FAILED = "captcha_failed"
    const val TOPIC_LIMIT = "topic_limit"
    const val DEVICE_LIMIT = "device_limit"
    const val DAILY_LIMIT = "daily_limit"

    /** A publish to a topic past the account's plan's topic cap: paused until the account is under it again. */
    const val TOPIC_DISABLED = "topic_disabled"
    const val NOT_FOUND = "not_found"
    const val UNKNOWN_TOPIC = "unknown_topic"
    const val METHOD_NOT_ALLOWED = "method_not_allowed"
    const val EMAIL_TAKEN = "email_taken"
    const val VAULT_CONFLICT = "vault_conflict"
    const val TOPIC_TAKEN = "topic_taken"
    const val PAIRING_TAKEN = "pairing_taken"
    const val PAIRING_NOT_MINTED = "pairing_not_minted"
    const val WRONG_TOPIC_KIND = "wrong_topic_kind"
    const val WEBHOOK_TOKEN_DIFFERS = "webhook_token_differs"
    const val WEBHOOK_TOKEN_TAKEN = "webhook_token_taken"
    const val CURSOR_EXPIRED = "cursor_expired"
    const val PAYLOAD_TOO_LARGE = "payload_too_large"
    const val RATE_LIMITED = "rate_limited"
    const val SERVER_ERROR = "server_error"
    const val CAPTCHA_UNAVAILABLE = "captcha_unavailable"
    const val SERVER_BUSY = "server_busy"

    /** `426`: this client is too old for the server ([UpdateRequired]). */
    const val UPDATE_REQUIRED = "update_required"

    /** Every code above with its HTTP status, as the Errors table pairs them; a socket closed with one is refused with that status. */
    val STATUS: Map<String, Int> = mapOf(
        BAD_REQUEST to 400, BAD_TOPIC_ID to 400, BAD_VERSION to 400, BAD_CIPHERTEXT to 400, BAD_EMAIL to 400, BAD_KEY to 400,
        BAD_VAULT to 400, BAD_BUNDLE to 400, BAD_DEVICE to 400, BAD_TTL to 400, BAD_PAYLOAD to 400, BAD_WEBHOOK_TOKEN to 400,
        BAD_TEMPLATE to 400,
        INVALID_TOKEN to 401, INVALID_CREDENTIALS to 401, INVALID_RECOVERY_KEY to 401, INVALID_SIGNATURE to 401,
        SIGNUP_CLOSED to 403, CAPTCHA_FAILED to 403, TOPIC_LIMIT to 403, DEVICE_LIMIT to 403, DAILY_LIMIT to 403,
        TOPIC_DISABLED to 403,
        NOT_FOUND to 404, UNKNOWN_TOPIC to 404,
        METHOD_NOT_ALLOWED to 405,
        EMAIL_TAKEN to 409, VAULT_CONFLICT to 409, TOPIC_TAKEN to 409, PAIRING_TAKEN to 409, PAIRING_NOT_MINTED to 409, WRONG_TOPIC_KIND to 409,
        WEBHOOK_TOKEN_DIFFERS to 409, WEBHOOK_TOKEN_TAKEN to 409,
        CURSOR_EXPIRED to 410,
        PAYLOAD_TOO_LARGE to 413,
        UPDATE_REQUIRED to 426,
        RATE_LIMITED to 429,
        SERVER_ERROR to 500,
        CAPTCHA_UNAVAILABLE to 503, SERVER_BUSY to 503,
    )
}
