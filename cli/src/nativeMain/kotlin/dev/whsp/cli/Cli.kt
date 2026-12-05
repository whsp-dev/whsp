package dev.whsp.cli

import dev.whsp.core.WhspProtocol
import io.ktor.client.HttpClient

const val ENV_SERVER = "WHSP_SERVER"
const val ENV_PUB_KEY = "WHSP_PUB_KEY"
const val ENV_SEC_KEY = "WHSP_SEC_KEY"

object ExitCode {
    const val OK = 0

    /** The server refused, or couldn't be reached. */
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
) {
    private val relay = { server: ServerUrl -> RelayClient(http, server) }

    suspend fun run(args: List<String>): Int {
        val command = args.firstOrNull()
        val rest = args.drop(1)
        val wantsHelp = rest.takeWhile { it != "--" }.any { it == "-h" || it == "--help" }
        return try {
            when {
                command == null -> usage(Help.MAIN)
                command in setOf("-h", "--help", "help") -> help(Help.of(rest.firstOrNull()) ?: Help.MAIN)
                wantsHelp -> help(Help.of(command) ?: Help.MAIN)
                command == "keygen" -> {
                    Args.parse(rest, options = emptySet(), flags = emptySet()).also { checkNoPositionals(it) }
                    Keygen(console).run()
                }
                command == "pub" -> {
                    val request = Publish.parse(Args.parse(rest, Publish.OPTIONS, emptySet()), env, input, nowMs())
                    Publish(relay, console).run(request)
                }
                command == "sub" -> {
                    val request = Subscribe.parse(Args.parse(rest, Subscribe.OPTIONS, Subscribe.FLAGS), env)
                    Subscribe(relay, console, formatTime, sleep).run(request)
                }
                else -> throw UsageException("unknown command '$command'")
            }
        } catch (e: UsageException) {
            console.err("whsp: ${e.message}")
            console.err(if (Help.of(command) != null) "Run 'whsp $command --help' for its options." else "Run 'whsp --help' for the commands.")
            ExitCode.USAGE
        } catch (e: ServerRefusal) {
            console.err("whsp: ${e.message}" + (e.code?.let { " ($it)" } ?: " (HTTP ${e.status})"))
            ExitCode.REFUSED
        } catch (e: Unreachable) {
            console.err("whsp: ${e.message}")
            ExitCode.REFUSED
        }
    }

    private fun checkNoPositionals(args: Args) {
        if (args.positionals.isNotEmpty()) throw UsageException("keygen takes no arguments")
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
