package dev.whsp.client

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Severity

/*
 * The one rule for what may reach a log line (docs/MOBILE.md, Logging), applied by RedactingLogWriter to every line the client and
 * the app log, whoever wrote it: never a password, a key of any kind, a token, a recovery key, a push token or installation id, a
 * message's title or body, or an email address. Lines are written not to carry them; this is what catches one that slips through,
 * above all in an exception's message, which quotes whatever the code that threw had at hand.
 */

/** What stands in for a value a log line may not carry. */
const val REDACTED = "[redacted]"

/** A whsp key or token: `whsp_tok_…`, `whsp_pub_…`, `whsp_sec_…`, `whsp_rec_…`, its prefix kept so a line still says which. */
private val prefixedSecret = Regex("""\b(whsp_[a-z]+_)[A-Za-z0-9_-]+""")

private val bearer = Regex("""(?i)\b(bearer)\s+\S+""")

private val email = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)+""")

/** A URL: its scheme and host are kept; any user info, query string and fragment go, and its path is redacted as text. */
private val url = Regex("""(?i)\b((?:https?|wss?)://)(?:[^/\s@]*@)?([^/?#\s,;\])"']*)([^?#\s,;\])"']*)(?:[?#][^\s,;\])"']*)?""")

/** A run long enough to be a key, a token, an id or a hash in base64, base64url or hex. */
private val longRun = Regex("""[A-Za-z0-9_-]{$LONG_RUN,}""")

private const val LONG_RUN = 20

/** A long run that reads as words (a class name, `end-to-end-encrypted`) rather than random characters: no digits, mostly lower case. */
private const val WORDLIKE_LOWER_SHARE = 0.7

/** [text] with every value a log line may not carry replaced by [REDACTED]. */
fun redact(text: String): String = text
    .replace(prefixedSecret) { "${it.groupValues[1]}$REDACTED" }
    .replace(bearer) { "${it.groupValues[1]} $REDACTED" }
    // URLs before emails: a URL's user info (`user:pw@host`) would read as one.
    .replace(url) { "${it.groupValues[1]}${it.groupValues[2]}${redactRuns(it.groupValues[3])}" }
    .replace(email, REDACTED)
    .let(::redactRuns)

private fun redactRuns(text: String): String = text.replace(longRun) { if (isWordlike(it.value)) it.value else REDACTED }

private fun isWordlike(run: String): Boolean = run.none { it.isDigit() } && run.count { it.isLowerCase() } >= run.length * WORDLIKE_LOWER_SHARE

/**
 * [error] and its causes as a log may carry them: each keeps its class name and its message, redacted; the message of an
 * [IllegalArgumentException] (and so of a `SerializationException`) is dropped whole, since it quotes the input it couldn't read,
 * which can be a vault, a message or a server's answer. On the JVM each keeps its stack trace, which holds only code locations.
 */
fun redacted(error: Throwable): Throwable = redactedChain(error, MAX_CAUSES)

private fun redactedChain(error: Throwable, depth: Int): Throwable {
    if (error is RedactedException) return error
    val cause = error.cause?.takeIf { depth > 0 && it !== error }?.let { redactedChain(it, depth - 1) }
    val message = if (error is IllegalArgumentException) null else error.message?.let(::redact)
    return RedactedException(error::class.qualifiedName ?: error::class.simpleName ?: "Throwable", message, cause).also { error.copyStackTraceTo(it) }
}

/** [error]'s chain in a line: `Unreachable: can't reach … ← HttpRequestTimeoutException: … ← SocketTimeoutException: …`. */
fun describe(error: Throwable): String = generateSequence(redacted(error)) { it.cause }.take(MAX_CAUSES + 1).joinToString(" ← ")

private const val MAX_CAUSES = 8

/** An exception as it may be logged: [name] is the class of the one it stands for, whose message, cause and trace it carries redacted. */
class RedactedException internal constructor(val name: String, message: String?, cause: Throwable?) : Exception(message, cause) {
    override fun toString(): String = message?.let { "$name: $it" } ?: name
}

/** Copies this exception's stack trace onto [target], where the platform keeps one that can be set (the JVM). */
internal expect fun Throwable.copyStackTraceTo(target: Throwable)

/** Hands every line to [delegate] with its message and its throwable redacted ([redact], [redacted]). */
class RedactingLogWriter(private val delegate: LogWriter) : LogWriter() {
    override fun isLoggable(tag: String, severity: Severity): Boolean = delegate.isLoggable(tag, severity)

    override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
        delegate.log(severity, redact(message), tag, throwable?.let(::redacted))
    }
}
