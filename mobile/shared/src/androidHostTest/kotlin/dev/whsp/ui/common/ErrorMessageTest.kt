package dev.whsp.ui.common

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Severity
import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.client.Unreachable
import dev.whsp.client.WhspLog
import dev.whsp.data.NewUrlUnsent
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.error_bad_payload
import dev.whsp.ui.resources.error_payload_too_large_send
import dev.whsp.ui.resources.error_payload_too_large_webhook
import dev.whsp.ui.resources.error_topic_disabled
import dev.whsp.ui.resources.error_topic_disabled_any
import dev.whsp.ui.resources.error_unknown_topic
import dev.whsp.ui.resources.error_webhook_new_url_unsent
import dev.whsp.ui.resources.error_webhook_url_stopped
import dev.whsp.ui.resources.error_wrong_topic_kind
import java.net.SocketTimeoutException
import kotlin.test.Test
import kotlin.test.assertEquals

class ErrorMessageTest {
    @Test
    fun `every failure a screen shows is logged with its causes at its level`() {
        val lines = mutableListOf<String>()
        WhspLog.start(Severity.Debug, Capture(lines))
        try {
            errorMessage(ServerRefusal(401, ErrorCode.INVALID_CREDENTIALS, "wrong password"), Doing.SignIn)
            errorMessage(Unreachable("http://192.168.1.20:8080", "connect timed out", SocketTimeoutException("connect timed out")), Doing.Load)
            errorMessage(ServerRefusal(500, ErrorCode.SERVER_ERROR, "server error"), Doing.Send)
            errorMessage(IllegalStateException("a bug"), Doing.Delete)
        } finally {
            WhspLog.stop()
        }
        assertEquals(
            listOf(
                "Info [Ui] SignIn failed: dev.whsp.client.ServerRefusal: wrong password",
                "Warn [Ui] Load failed: dev.whsp.client.Unreachable: can't reach http://192.168.1.20:8080: connect timed out ← " +
                    "java.net.SocketTimeoutException: connect timed out",
                "Warn [Ui] Send failed: dev.whsp.client.ServerRefusal: server error",
                "Error [Ui] Delete failed: java.lang.IllegalStateException: a bug",
            ),
            lines,
        )
    }

    @Test
    fun `the webhook refusals are said in words of their own`() {
        val said = listOf(
            ErrorCode.WRONG_TOPIC_KIND to 409,
            ErrorCode.BAD_PAYLOAD to 400,
        ).map { (code, status) -> errorMessage(ServerRefusal(status, code, code), Doing.Send) }
        assertEquals(
            listOf(
                UiMessage(Res.string.error_wrong_topic_kind),
                UiMessage(Res.string.error_bad_payload),
            ),
            said,
        )
    }

    @Test
    fun `a paused topic says the plan's cap or without one says so without a number`() {
        val capped = ServerRefusal(403, ErrorCode.TOPIC_DISABLED, ErrorCode.TOPIC_DISABLED, limit = 5)
        assertEquals(UiMessage(Res.string.error_topic_disabled, listOf("5")), errorMessage(capped, Doing.Send))
        val uncapped = ServerRefusal(403, ErrorCode.TOPIC_DISABLED, ErrorCode.TOPIC_DISABLED)
        assertEquals(UiMessage(Res.string.error_topic_disabled_any), errorMessage(uncapped, Doing.Post))
    }

    @Test
    fun `an unknown topic while posting to a webhook url says the url stopped not that the topic went`() {
        val unknown = ServerRefusal(404, ErrorCode.UNKNOWN_TOPIC, ErrorCode.UNKNOWN_TOPIC)
        assertEquals(UiMessage(Res.string.error_webhook_url_stopped), errorMessage(unknown, Doing.Post))
        assertEquals(UiMessage(Res.string.error_unknown_topic), errorMessage(unknown, Doing.Send))
    }

    @Test
    fun `a message too large for a webhook says the webhook cap not a sealed message's`() {
        val tooLarge = ServerRefusal(413, ErrorCode.PAYLOAD_TOO_LARGE, ErrorCode.PAYLOAD_TOO_LARGE)
        assertEquals(UiMessage(Res.string.error_payload_too_large_webhook), errorMessage(tooLarge, Doing.Post))
        assertEquals(UiMessage(Res.string.error_payload_too_large_send), errorMessage(tooLarge, Doing.Send))
    }

    @Test
    fun `a new url the server didn't take says it's saved and logs as loud as what stopped it`() {
        val refused = NewUrlUnsent(ServerRefusal(409, ErrorCode.WEBHOOK_TOKEN_TAKEN, ErrorCode.WEBHOOK_TOKEN_TAKEN))
        assertEquals(UiMessage(Res.string.error_webhook_new_url_unsent), errorMessage(refused, Doing.Vault))
        assertEquals(Severity.Info, logLevel(refused))
        assertEquals(Severity.Warn, logLevel(NewUrlUnsent(Unreachable("http://192.168.1.20:8080", "connect timed out", null))))
    }

    private class Capture(private val lines: MutableList<String>) : LogWriter() {
        override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
            lines += "$severity [$tag] $message: " + generateSequence(throwable) { it.cause }.joinToString(" ← ")
        }
    }
}
