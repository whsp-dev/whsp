package dev.whsp.cli

import dev.whsp.core.WhspProtocol
import io.ktor.client.HttpClient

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

/** `--server`, else `WHSP_SERVER`, else `https://whsp.dev`. */
internal fun serverUrl(args: Args, env: (String) -> String?): ServerUrl =
    ServerUrl.parse(args.single("server") ?: env(ENV_SERVER)?.takeIf { it.isNotBlank() } ?: WhspProtocol.DEFAULT_SERVER_URL)

/**
 * The `whsp` command line: picks the command, runs it, and turns what went wrong into a line on standard error and an [ExitCode].
 * Everything outside the process (the network, the environment, stdin, the terminal, the clock) comes in through the constructor.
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
                wantsHelp -> help(Help.of(command) ?: Help.MAIN)
                else -> commands[command]?.invoke(rest) ?: throw UsageException("unknown command '$command'")
            }
        } catch (e: UsageException) {
            console.err("whsp: ${e.message}")
            console.err(if (Help.of(command) != null) "Run 'whsp $command --help' for its options." else "Run 'whsp --help' for the commands.")
            ExitCode.USAGE
        } catch (e: ServerRefusal) {
            if (e.code == Login.INVALID_TOKEN) {
                console.err("whsp: the server no longer accepts this device's sign-in (${e.code}): run 'whsp login --force' to sign in again")
            } else {
                console.err("whsp: ${e.message}" + (e.code?.let { " ($it)" } ?: " (HTTP ${e.status})"))
            }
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
        "keygen" to { rest ->
            Args.parse(rest, options = emptySet(), flags = emptySet()).also { checkNoPositionals(it) }
            Keygen(console).run()
        },
        "pub" to { rest ->
            val request = Publish.parse(Args.parse(rest, Publish.OPTIONS, emptySet()), env, input, nowMs(), vaultTopics)
            Publish(relay, console).run(request)
        },
        "sub" to { rest ->
            val request = Subscribe.parse(Args.parse(rest, Subscribe.OPTIONS, Subscribe.FLAGS), env, vaultTopics)
            Subscribe(relay, console, formatTime, sleep).run(request)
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

    private fun checkNoPositionals(args: Args) {
        if (args.positionals.isNotEmpty()) throw UsageException("keygen takes no arguments")
    }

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
