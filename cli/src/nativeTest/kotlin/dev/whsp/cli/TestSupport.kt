package dev.whsp.cli

import dev.whsp.server.ServerConfig
import dev.whsp.server.WhspDatabase
import dev.whsp.server.WhspServices
import dev.whsp.server.whspModule
import io.ktor.client.HttpClient
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import kotlinx.coroutines.runBlocking

class RecordingConsole : Console {
    val out = ArrayList<String>()
    val err = ArrayList<String>()

    override fun out(line: String) {
        out += line
    }

    override fun err(line: String) {
        err += line
    }
}

/** Standard input: [text] piped in, or a terminal when null. */
class FakeInput(private val text: String? = null) : Input {
    override val isTerminal: Boolean get() = text == null

    override fun readAll(): String = text.orEmpty()
}

class CliRun(val code: Int, val out: List<String>, val err: List<String>)

/** Runs the CLI with [args] over [http], with only [env] in the environment, [stdin] piped in, times shown as `t<epoch ms>`. */
suspend fun runCli(
    http: HttpClient,
    vararg args: String,
    env: Map<String, String> = emptyMap(),
    stdin: String? = null,
    console: RecordingConsole = RecordingConsole(),
    sleep: suspend (Long) -> Unit = {},
): CliRun {
    val cli = Cli(http, env::get, FakeInput(stdin), console, nowMs = { 1_800_000_000_000L }, formatTime = { "t$it" }, sleep = sleep)
    val code = cli.run(args.toList())
    return CliRun(code, console.out, console.err)
}

/** A whsp server, in process, listening on a local port over an in-memory database that outlives a restart. */
class LocalRelay(private val database: WhspDatabase) {
    private var engine: EmbeddedServer<*, *>? = null
    private var port = 0

    val url: String get() = "http://127.0.0.1:$port"

    /** Starts on a free port the first time, and on the same one after a [stop]. */
    suspend fun start() {
        val server = embeddedServer(
            CIO,
            configure = {
                connector {
                    host = "127.0.0.1"
                    port = this@LocalRelay.port
                }
                // A restart binds the port the last run just closed.
                reuseAddress = true
            },
        ) { whspModule(WhspServices(ServerConfig(), database)) }
        server.startSuspend(wait = false)
        port = server.engine.resolvedConnectors().first().port
        engine = server
    }

    suspend fun stop() {
        engine?.stopSuspend(gracePeriodMillis = 0, timeoutMillis = 1000)
        engine = null
    }
}

/**
 * Runs [block] against a fresh [LocalRelay], with the HTTP client the CLI uses. A real server, not Ktor's test engine: that has no
 * WebSockets on Kotlin/Native.
 */
fun withRelay(block: suspend (http: HttpClient, relay: LocalRelay) -> Unit) = runBlocking {
    val database = WhspDatabase.inMemory()
    val relay = LocalRelay(database)
    val http = HttpClient { configureWhsp() }
    try {
        relay.start()
        block(http, relay)
    } finally {
        http.close()
        relay.stop()
        database.close()
    }
}
