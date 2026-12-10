package dev.whsp.ui.common

import co.touchlab.kermit.Severity
import dev.whsp.client.ErrorCode
import dev.whsp.client.LogTag
import dev.whsp.client.ServerRefusal
import dev.whsp.client.TopicNameProblem
import dev.whsp.client.TopicNames
import dev.whsp.client.Unreachable
import dev.whsp.client.VaultKeptChanging
import dev.whsp.client.WhspLog
import dev.whsp.core.WhspProtocol
import dev.whsp.data.NewUrlUnsent
import dev.whsp.data.TopicNameRefused
import dev.whsp.data.VaultUnreadable
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.error_bad_email
import dev.whsp.ui.resources.error_bad_payload
import dev.whsp.ui.resources.error_bad_ttl
import dev.whsp.ui.resources.error_captcha_failed
import dev.whsp.ui.resources.error_captcha_unavailable
import dev.whsp.ui.resources.error_daily_limit
import dev.whsp.ui.resources.error_daily_limit_any
import dev.whsp.ui.resources.error_device_limit
import dev.whsp.ui.resources.error_device_limit_any
import dev.whsp.ui.resources.error_email_taken
import dev.whsp.ui.resources.error_invalid_credentials
import dev.whsp.ui.resources.error_invalid_password
import dev.whsp.ui.resources.error_invalid_token
import dev.whsp.ui.resources.error_message_gone
import dev.whsp.ui.resources.error_payload_too_large_send
import dev.whsp.ui.resources.error_payload_too_large_vault
import dev.whsp.ui.resources.error_payload_too_large_webhook
import dev.whsp.ui.resources.error_rate_limited
import dev.whsp.ui.resources.error_rate_limited_minutes
import dev.whsp.ui.resources.error_rate_limited_seconds
import dev.whsp.ui.resources.error_rate_limited_send
import dev.whsp.ui.resources.error_rate_limited_send_minutes
import dev.whsp.ui.resources.error_rate_limited_send_seconds
import dev.whsp.ui.resources.error_refused
import dev.whsp.ui.resources.error_server
import dev.whsp.ui.resources.error_server_busy
import dev.whsp.ui.resources.error_signup_closed
import dev.whsp.ui.resources.error_something
import dev.whsp.ui.resources.error_topic_disabled
import dev.whsp.ui.resources.error_topic_disabled_any
import dev.whsp.ui.resources.error_topic_limit
import dev.whsp.ui.resources.error_topic_name_blank
import dev.whsp.ui.resources.error_topic_name_taken
import dev.whsp.ui.resources.error_topic_name_too_long
import dev.whsp.ui.resources.error_topic_taken
import dev.whsp.ui.resources.error_unknown_topic
import dev.whsp.ui.resources.error_unreachable
import dev.whsp.ui.resources.error_vault_conflict
import dev.whsp.ui.resources.error_vault_unreadable
import dev.whsp.ui.resources.error_webhook_new_url_unsent
import dev.whsp.ui.resources.error_webhook_url_stopped
import dev.whsp.ui.resources.error_wrong_topic_kind
import kotlin.math.ceil
import kotlin.math.max

/**
 * What the app tells a person when [error] stopped what they were [doing], as the web says it (web/src/lib/app/messages.ts): by the
 * server's error code and status, never its message, which is for logs. Every failure a screen shows comes through here, so here
 * it's logged, with its causes ([logLevel]).
 */
fun errorMessage(error: Throwable, doing: Doing): UiMessage {
    val level = logLevel(error)
    uiLog.logBlock(level, uiLog.tag, error) { "$doing failed" }
    return when (error) {
        is VaultUnreadable -> UiMessage(Res.string.error_vault_unreadable)
        is Unreachable -> UiMessage(Res.string.error_unreachable)
        is ServerRefusal -> refusalMessage(error, doing)
        is VaultKeptChanging -> UiMessage(Res.string.error_vault_conflict)
        is TopicNameRefused -> topicNameMessage(error.problem)
        is NewUrlUnsent -> UiMessage(Res.string.error_webhook_new_url_unsent)
        else -> UiMessage(Res.string.error_something)
    }
}

private val uiLog = WhspLog.logger(LogTag.UI)

/**
 * How loud a failure a screen shows is (docs/MOBILE.md, Logging): a refusal the person can act on (a wrong password, a name
 * taken) is Info; no connection, a server's error and a vault that won't open are Warn; anything else is a bug, Error.
 */
internal fun logLevel(error: Throwable): Severity = when {
    error is NewUrlUnsent -> logLevel(error.cause)
    error is ServerRefusal && error.status < SERVER_ERRORS -> Severity.Info
    error is TopicNameRefused || error is VaultKeptChanging -> Severity.Info
    error is ServerRefusal || error is Unreachable || error is VaultUnreadable -> Severity.Warn
    else -> Severity.Error
}

private fun refusalMessage(error: ServerRefusal, doing: Doing): UiMessage = when (error.code) {
    ErrorCode.INVALID_CREDENTIALS ->
        UiMessage(if (doing == Doing.DeleteAccount) Res.string.error_invalid_password else Res.string.error_invalid_credentials)
    ErrorCode.EMAIL_TAKEN -> UiMessage(Res.string.error_email_taken)
    ErrorCode.BAD_EMAIL -> UiMessage(Res.string.error_bad_email)
    ErrorCode.SIGNUP_CLOSED -> UiMessage(Res.string.error_signup_closed)
    ErrorCode.CAPTCHA_FAILED -> UiMessage(Res.string.error_captcha_failed)
    ErrorCode.CAPTCHA_UNAVAILABLE -> UiMessage(Res.string.error_captcha_unavailable)
    ErrorCode.NOT_FOUND -> if (doing == Doing.Delete) UiMessage(Res.string.error_message_gone) else byStatus(error)
    ErrorCode.UNKNOWN_TOPIC -> UiMessage(if (doing == Doing.Post) Res.string.error_webhook_url_stopped else Res.string.error_unknown_topic)
    ErrorCode.BAD_TTL -> UiMessage(Res.string.error_bad_ttl)
    ErrorCode.INVALID_TOKEN -> UiMessage(Res.string.error_invalid_token)
    ErrorCode.VAULT_CONFLICT -> UiMessage(Res.string.error_vault_conflict)
    ErrorCode.TOPIC_LIMIT ->
        UiMessage(Res.string.error_topic_limit, listOf((error.limit ?: WhspProtocol.MAX_TOPICS_PER_ACCOUNT).toString()))
    ErrorCode.DEVICE_LIMIT -> deviceLimit(error)
    ErrorCode.DAILY_LIMIT ->
        error.limit?.let { UiMessage(Res.string.error_daily_limit, listOf(it.toString())) } ?: UiMessage(Res.string.error_daily_limit_any)
    ErrorCode.TOPIC_DISABLED -> pausedMessage(error.limit)
    ErrorCode.TOPIC_TAKEN -> UiMessage(Res.string.error_topic_taken)
    ErrorCode.WRONG_TOPIC_KIND -> UiMessage(Res.string.error_wrong_topic_kind)
    ErrorCode.BAD_PAYLOAD -> UiMessage(Res.string.error_bad_payload)
    ErrorCode.PAYLOAD_TOO_LARGE -> UiMessage(
        when {
            // A webhook's body has its own, smaller cap than a sealed message's (docs/PROTOCOL.md, Webhooks).
            doing == Doing.Post -> Res.string.error_payload_too_large_webhook
            doing.sends -> Res.string.error_payload_too_large_send
            else -> Res.string.error_payload_too_large_vault
        },
    )
    ErrorCode.RATE_LIMITED -> rateLimited(error.retryAfterSeconds, doing.sends)
    ErrorCode.SERVER_BUSY -> UiMessage(Res.string.error_server_busy)
    else -> byStatus(error)
}

/** The device cap is the server's: it names its number, and a refusal without one says so without a number of the app's. */
private fun deviceLimit(error: ServerRefusal): UiMessage =
    error.limit?.let { UiMessage(Res.string.error_device_limit, listOf(it.toString())) } ?: UiMessage(Res.string.error_device_limit_any)

/**
 * Why a paused topic takes no messages: the plan takes them on its [cap] oldest topics, and deleting one of those (not a paused
 * one) brings the oldest paused topic back. It names the plan's limit only: the app sells nothing and points nowhere to pay (the
 * stores' rules).
 */
fun pausedMessage(cap: Int?): UiMessage =
    cap?.let { UiMessage(Res.string.error_topic_disabled, listOf(it.toString())) } ?: UiMessage(Res.string.error_topic_disabled_any)

private fun rateLimited(seconds: Long?, sending: Boolean): UiMessage = when {
    seconds == null -> UiMessage(if (sending) Res.string.error_rate_limited_send else Res.string.error_rate_limited)
    seconds < WAIT_IN_SECONDS_BELOW -> UiMessage(
        if (sending) Res.string.error_rate_limited_send_seconds else Res.string.error_rate_limited_seconds,
        listOf(max(1L, seconds).toString()),
    )
    else -> UiMessage(
        if (sending) Res.string.error_rate_limited_send_minutes else Res.string.error_rate_limited_minutes,
        listOf(ceil(seconds / SECONDS_PER_MINUTE).toLong().toString()),
    )
}

/** Why a topic's name won't do, under its field (the web's words). */
fun topicNameMessage(problem: TopicNameProblem): UiMessage = when (problem) {
    TopicNameProblem.BLANK -> UiMessage(Res.string.error_topic_name_blank)
    TopicNameProblem.TOO_LONG -> UiMessage(Res.string.error_topic_name_too_long, listOf(TopicNames.MAX.toString()))
    TopicNameProblem.TAKEN -> UiMessage(Res.string.error_topic_name_taken)
}

/** A code this app doesn't know yet: the status family says enough. */
private fun byStatus(error: ServerRefusal): UiMessage = if (error.status >=
    SERVER_ERRORS
) {
    UiMessage(Res.string.error_server)
} else {
    UiMessage(Res.string.error_refused, listOf(error.code ?: error.status.toString()))
}

private const val WAIT_IN_SECONDS_BELOW = 90
private const val SECONDS_PER_MINUTE = 60.0
private const val SERVER_ERRORS = 500

// A message going out, sealed here or posted to a webhook URL: the two say a size or a rate limit the same way.
private val Doing.sends: Boolean get() = this == Doing.Send || this == Doing.Post
