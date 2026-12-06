package dev.whsp.client

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import co.touchlab.kermit.mutableLoggerConfigInit
import co.touchlab.kermit.platformLogWriter

/** The areas a log line comes from: its tag (docs/MOBILE.md, Logging). */
object LogTag {
    /** The client's HTTP requests, and answers that aren't a whsp server's. */
    const val API = "Api"

    /** The account and topic WebSockets: connected, closed, dropped. */
    const val SOCKET = "Socket"

    /** Signing in and out, the sealed session, the vault. */
    const val SESSION = "Session"

    /** Keeping the inbox's cache in step with the server: the delta, history pages, reconnecting. */
    const val SYNC = "Sync"

    /** Push: registering with the push service and the server, and wake-ups. */
    const val PUSH = "Push"

    /** Where the session is sealed on the phone (the Android Keystore). */
    const val SECRETS = "Secrets"

    /** A failure a screen tells a person about. */
    const val UI = "Ui"
}

/**
 * The client's and the app's logging, on Kermit: off until [start], which a program calls once (the app at launch, the CLI when
 * `WHSP_LOG` asks for it). Every line goes through [RedactingLogWriter], whoever writes it. Its own configuration, not Kermit's
 * global one, so a program that logs on its own (the server, in the client's tests) is untouched.
 */
object WhspLog {
    private val config = mutableLoggerConfigInit(minSeverity = Severity.Assert)

    /** Logs lines of [minSeverity] and up to [writer] (Logcat on Android), redacted. */
    fun start(minSeverity: Severity, writer: LogWriter = platformLogWriter()) {
        config.minSeverity = minSeverity
        config.logWriterList = listOf(RedactingLogWriter(writer))
    }

    /** Logs nothing again. */
    fun stop() {
        config.logWriterList = emptyList()
        config.minSeverity = Severity.Assert
    }

    /** The logger for [tag], one of [LogTag]. */
    fun logger(tag: String): Logger = Logger(config, tag)
}

internal val socketLog = WhspLog.logger(LogTag.SOCKET)
