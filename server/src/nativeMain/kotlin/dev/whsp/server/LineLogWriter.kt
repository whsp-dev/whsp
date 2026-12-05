package dev.whsp.server

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import platform.posix.fflush
import platform.posix.fputs
import platform.posix.stdout
import kotlin.time.Clock

/*
 * What a log line may carry: ids the server made (a request id, which is checked before it's used), exception classes, status
 * and error codes, counts and settings. Never tokens, keys, emails, bodies, query strings or client addresses, and never an
 * exception's message or stack trace, which can quote any of them.
 */

/** One event per line on stdout, flushed at once so nothing is lost if the process dies. */
class LineLogWriter(private val write: (String) -> Unit = ::writeStdout, private val timestamp: () -> String = { Clock.System.now().toString() }) :
    LogWriter() {
    override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
        write("${timestamp()} ${severity.name.uppercase().padEnd(LABEL_WIDTH)} [$tag] ${message.replace(Regex("[\\r\\n]+"), " ")}\n")
    }

    private companion object {
        const val LABEL_WIDTH = 5
    }
}

/** Sends every log line from info up through [writer]. */
fun configureLogging(writer: LogWriter = LineLogWriter()) {
    Logger.setLogWriters(writer)
    Logger.setMinSeverity(Severity.Info)
}

private fun writeStdout(text: String) {
    fputs(text, stdout)
    fflush(stdout)
}
