package dev.whsp.cli

import dev.whsp.client.AccountClient
import dev.whsp.client.ErrorCode
import dev.whsp.client.RelayClient
import dev.whsp.client.ServerRefusal
import dev.whsp.client.ServerUrl
import dev.whsp.client.Unreachable
import dev.whsp.client.UpdateRequired
import dev.whsp.client.VaultSnapshot
import dev.whsp.core.WhspProtocol
import io.ktor.client.HttpClient
import kotlinx.serialization.json.Json

const val ENV_SERVER = "WHSP_SERVER"
const val ENV_PUB_KEY = "WHSP_PUB_KEY"
const val ENV_SEC_KEY = "WHSP_SEC_KEY"

object ExitCode {
    const val OK = 0

    /** The server refused or couldn't be reached, or the command couldn't be done (not signed in, a topic that isn't there). */
    const val REFUSED = 1

    /** The command line can't be run as written. */
    const val USAGE = 2
}

/** How the CLI reads and writes JSON: its session file, `sub --json`, and what it reads from the vault. */
internal val cliJson = Json {
    encodeDefaults = true
    explicitNulls = true
    ignoreUnknownKeys = true
}

/** `--server`, else `WHSP_SERVER`, else `https://whsp.dev`. */
internal fun serverUrl(args: Args, env: (String) -> String?): ServerUrl =
    parseServer(args.single("server") ?: env(ENV_SERVER)?.takeIf { it.isNotBlank() } ?: WhspProtocol.DEFAULT_SERVER_URL)

/** A server URL from the command line, the environment or the session file. */
internal fun parseServer(raw: String): ServerUrl =
    ServerUrl.parseOrNull(raw) ?: throw UsageException("the server must be an http:// or https:// URL, not '$raw'")

/**
 * What the CLI says about a refusal: its own words for the codes it knows, else the server's sentence with the code. It goes by the
 * code (docs/PROTOCOL.md, Errors), never by the server's sentence, which may change.
 */
internal fun refusalMessage(e: ServerRefusal): String = when (e.code) {
    ErrorCode.INVALID_TOKEN -> "the server no longer accepts this device's sign-in (${e.code}): run 'whsp login --force' to sign in again"
    ErrorCode.TOPIC_LIMIT -> {
        val held = e.limit?.let { "this account has ${count(it, "topic")}, the most this server lets it hold" }
            ?: "this account has as many topics as this server lets it hold"
        "$held: remove one ('whsp topics rm <name>') to add another (${e.code})"
    }
    ErrorCode.TOPIC_DISABLED -> {
        val oldest = e.limit?.let { "the account's plan takes messages on its ${count(it, "oldest topic")}" }
            ?: "the account has more topics than its plan takes"
        "this topic is paused: $oldest. Upgrade the plan, or remove a topic ('whsp topics rm <name>'), to turn it back on (${e.code})"
    }
    ErrorCode.DAILY_LIMIT -> {
        val sent = e.limit?.let { "this account's topics have sent their ${count(it, "message")} for today" }
            ?: "this account's topics have sent as many messages as this server takes in a day"
        val wait = e.retryAfterSeconds?.let { "in ${waitFor(it)}, " }.orEmpty()
        "$sent: sending works again ${wait}when the next day starts (UTC) (${e.code})"
    }
    ErrorCode.RATE_LIMITED -> "too many requests from this address: try again ${e.retryAfterSeconds?.let { "in ${waitFor(it)}" } ?: "in a minute"} (${e.code})"
    ErrorCode.SERVER_BUSY -> "the server is busy: try again in a moment (${e.code})"
    ErrorCode.BAD_TTL -> "this server doesn't take that lifetime: ${e.message} (${e.code})"
    else -> "${e.message}" + (e.code?.let { " ($it)" } ?: " (HTTP ${e.status})")
}

private const val SECONDS_PER_MINUTE = 60L

private const val MINUTES_PER_HOUR = 60L

/** `1 topic`, `5 topics`. */
private fun count(n: Int, thing: String): String = if (n == 1) "1 $thing" else "$n ${thing}s"

/** [seconds] as people say it: seconds under a minute and a half, whole minutes under an hour and a half, else hours and minutes. */
internal fun waitFor(seconds: Long): String {
    val minutes = (seconds + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE
    return when {
        seconds < SECONDS_PER_MINUTE * 3 / 2 -> "${seconds.coerceAtLeast(1)} s"
        minutes < MINUTES_PER_HOUR * 3 / 2 -> "$minutes min"
        minutes % MINUTES_PER_HOUR == 0L -> "${minutes / MINUTES_PER_HOUR} h"
        else -> "${minutes / MINUTES_PER_HOUR} h ${minutes % MINUTES_PER_HOUR} min"
    }
}

/**
 * The `whsp` command line: picks the command, runs it, and turns what went wrong into a line on standard error and an [ExitCode].
 * Everything outside the process (the network, the environment, stdin, the terminal, the clock, how it was installed) comes in
 * through the constructor: [upgradeAdvice] says how to update this whsp, asked only when it's too old.
 */
class Cli(
    private val http: HttpClient,
    private val env: (String) -> String?,
    private val input: Input,
    private val console: Console,
    private val nowMs: () -> Long,
    private val formatTime: (Long) -> String,
    private val sleep: suspend (Long) -> Unit,
    private val browser: Browser,
    private val hostName: String,
    private val upgradeAdvice: () -> String,
) {
    private val relay = { server: ServerUrl -> RelayClient(http, server) }
    private val account = { server: ServerUrl -> AccountClient(http, server) }

    /** The session file, found from the environment when a command first needs it. */
    private val sessionFile by lazy { SessionFile.locate(env) }

    private val vaultTopics = object : TopicSource {
        override fun session(keyHint: String): Session = sessionFile.read() ?: throw notSignedIn(keyHint)

        override suspend fun read(session: Session): VaultSnapshot = vault(session).read()
    }

    suspend fun run(args: List<String>): Int {
        val command = args.firstOrNull()
        val rest = args.drop(1)
        val wantsHelp = rest.takeWhile { it != "--" }.any { it == "-h" || it == "--help" }
        return try {
            when {
                command == null -> usage(Help.MAIN)
                command in setOf("-h", "--help", "help") -> help(Help.of(rest.firstOrNull()) ?: Help.MAIN)
                command in setOf("--version", "version") -> help("whsp $VERSION")
                wantsHelp -> help(Help.of(command) ?: Help.MAIN)
                else -> commands[command]?.invoke(rest) ?: throw UsageException("unknown command '$command'")
            }
        } catch (e: UsageException) {
            console.err("whsp: ${e.message}")
            console.err(if (Help.of(command) != null) "Run 'whsp $command --help' for its options." else "Run 'whsp --help' for the commands.")
            ExitCode.USAGE
        } catch (e: UpdateRequired) {
            console.err("whsp: ${tooOld(e.server ?: "this server", e.minVersion?.let { "which needs $it or later" }, upgradeAdvice())}")
            ExitCode.REFUSED
        } catch (e: VaultTooNew) {
            console.err("whsp: ${tooOld(e.server, "where this vault was saved by a newer whsp", upgradeAdvice())}")
            ExitCode.REFUSED
        } catch (e: ServerRefusal) {
            console.err("whsp: ${refusalMessage(e)}")
            ExitCode.REFUSED
        } catch (e: Unreachable) {
            console.err("whsp: ${e.message}")
            ExitCode.REFUSED
        } catch (e: CommandFailure) {
            console.err("whsp: ${e.message}")
            ExitCode.REFUSED
        }
    }

    private val commands: Map<String, suspend (List<String>) -> Int> = mapOf(
        "pub" to { rest ->
            val request = Publish.parse(Args.parse(rest, Publish.OPTIONS, emptySet()), env, input, nowMs(), vaultTopics)
            Publish(relay, console).run(request)
        },
        "sub" to { rest ->
            val request = Subscribe.parse(Args.parse(rest, Subscribe.OPTIONS, Subscribe.FLAGS), env, vaultTopics)
            Subscribe(relay, console, formatTime, sleep).run(request)
        },
        "bridge" to { rest ->
            val request = Bridge.parse(Args.parse(rest, Bridge.OPTIONS, emptySet()), env)
            val minimum: suspend () -> String? = { account(request.server).config().minVersions.bridge }
            Bridge(relay(request.server), console, nowMs, minimum, sleep).serve(request)
        },
        "login" to { rest ->
            val args = Args.parse(rest, Login.OPTIONS, Login.FLAGS)
            if (args.positionals.isNotEmpty()) throw UsageException("login takes no arguments; name this device with --name")
            login().login(serverUrl(args, env), Login.deviceName(args, hostName), openBrowser = !args.has("no-browser"), replace = args.has("force"))
        },
        "logout" to { rest ->
            checkNoArguments("logout", rest)
            login().logout()
        },
        "whoami" to { rest ->
            val args = Args.parse(rest, options = emptySet(), flags = setOf("check"))
            if (args.positionals.isNotEmpty()) throw UsageException("whoami takes no arguments")
            login().whoami(check = args.has("check"))
        },
        "topics" to { rest ->
            val args = Args.parse(rest, options = emptySet(), Topics.FLAGS)
            val session = sessionFile.read() ?: throw CommandFailure("not signed in: run 'whsp login'")
            Topics(vault(session), session.server, console, input, nowMs).run(args)
        },
    )

    private fun login() = Login(account, sessionFile, console, browser, nowMs, sleep)

    private fun vault(session: Session) = Vault(account(session.serverUrl), session, nowMs)

    private fun checkNoArguments(command: String, rest: List<String>) {
        Args.parse(rest, options = emptySet(), flags = emptySet())
        if (rest.isNotEmpty()) throw UsageException("$command takes no arguments")
    }

    private fun help(text: String): Int {
        console.out(text)
        return ExitCode.OK
    }

    private fun usage(text: String): Int {
        console.err(text)
        return ExitCode.USAGE
    }
}
