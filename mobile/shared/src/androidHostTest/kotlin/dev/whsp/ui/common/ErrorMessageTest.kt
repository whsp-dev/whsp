package dev.whsp.ui.common

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Severity
import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.client.Unreachable
import dev.whsp.client.WhspLog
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

    private class Capture(private val lines: MutableList<String>) : LogWriter() {
        override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
            lines += "$severity [$tag] $message: " + generateSequence(throwable) { it.cause }.joinToString(" ← ")
        }
    }
}
