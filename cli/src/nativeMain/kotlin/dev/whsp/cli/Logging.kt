package dev.whsp.cli

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Severity
import dev.whsp.client.WhspLog

const val ENV_LOG = "WHSP_LOG"

/**
 * The client's log (docs/MOBILE.md, Logging), on standard error, for finding out why a command failed: off unless `WHSP_LOG` names a
 * level (`debug`, `info`, `warn` or `error`), so a person's terminal and a script's output carry only what the command says.
 * Anything else in it is a usage error, said once before the command runs.
 */
internal fun startLogging(env: (String) -> String?, console: Console) {
    val raw = env(ENV_LOG)?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return
    val level = LOG_LEVELS[raw]
    if (level == null) {
        console.err("whsp: $ENV_LOG must be one of ${LOG_LEVELS.keys.joinToString(", ")}, not '$raw': logging stays off")
        return
    }
    WhspLog.start(level, ConsoleLogWriter(console))
}

private val LOG_LEVELS = mapOf("debug" to Severity.Debug, "info" to Severity.Info, "warn" to Severity.Warn, "error" to Severity.Error)

/** One line per entry on [console]'s standard error: `whsp: [Api] INFO  POST /v1/auth/login failed: Unreachable: … ← …`. */
internal class ConsoleLogWriter(private val console: Console) : LogWriter() {
    override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
        // The throwable is already redacted (WhspLog's writer), its causes each a RedactedException with its own class name.
        val causes = generateSequence(throwable) { it.cause }.joinToString(" ← ")
        val line = if (causes.isEmpty()) message else "$message: $causes"
        console.err("whsp: [$tag] ${severity.name.uppercase().padEnd(LABEL_WIDTH)} ${line.replace(Regex("[\\r\\n]+"), " ")}")
    }

    private companion object {
        const val LABEL_WIDTH = 5
    }
}
