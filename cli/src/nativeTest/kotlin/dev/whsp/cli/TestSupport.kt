package dev.whsp.cli

import dev.whsp.client.configureWhsp
import dev.whsp.core.TopicKeyPair
import dev.whsp.server.Clock
import dev.whsp.server.ServerConfig
import dev.whsp.server.WhspDatabase
import dev.whsp.server.WhspServices
import dev.whsp.server.whspModule
import io.ktor.client.HttpClient
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.response.respondText
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import platform.posix.chmod
import platform.posix.closedir
import platform.posix.fclose
import platform.posix.fgets
import platform.posix.fopen
import platform.posix.fputs
import platform.posix.getcwd
import platform.posix.mkdtemp
import platform.posix.opendir
import platform.posix.readdir
import platform.posix.rmdir
import platform.posix.stat
import platform.posix.unlink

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

    private val lines = text?.lines().orEmpty().toMutableList()

    override fun readAll(): String = text.orEmpty()

    override fun readLine(): String? = lines.removeFirstOrNull()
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
    browser: Browser = Browser {},
): CliRun {
    val cli = Cli(
        http, env::get, FakeInput(stdin), console, nowMs = { 1_800_000_000_000L }, formatTime = { "t$it" }, sleep = sleep,
        browser = browser, hostName = "test-host",
    )
    val code = cli.run(args.toList())
    return CliRun(code, console.out, console.err)
}

/**
 * A whsp server, in process, listening on a local port over an in-memory database that outlives a restart. [olderThanWebhooks]
 * answers `GET /v1/config` as a server from before webhook topics did, without `allow_webhooks`. While [updateRequired] is set,
 * it refuses to register a topic as a server that wants a newer client does, `426 update_required`.
 */
class LocalRelay(
    private val database: WhspDatabase,
    private val clock: Clock = Clock.System,
    private val config: ServerConfig = ServerConfig(),
    private val olderThanWebhooks: Boolean = false,
) {
    private var engine: EmbeddedServer<*, *>? = null
    private var port = 0
    private var accounts = 0

    var updateRequired = false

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
        ) {
            if (olderThanWebhooks) {
                intercept(ApplicationCallPipeline.Plugins) {
                    if (call.request.path() == "/v1/config") {
                        call.respondText("""{"version":1,"allow_signup":true}""", ContentType.Application.Json)
                        finish()
                    }
                }
            }
            intercept(ApplicationCallPipeline.Plugins) {
                if (updateRequired && call.request.httpMethod == HttpMethod.Put && call.request.path().startsWith("/v1/account/topics/")) {
                    val body = """{"error":"update_required","message":"This version of whsp is too old for this server: update it"}"""
                    call.respondText(body, ContentType.Application.Json, HttpStatusCode.UpgradeRequired)
                    finish()
                }
            }
            whspModule(WhspServices(config, database, clock))
        }
        server.startSuspend(wait = false)
        port = server.engine.resolvedConnectors().first().port
        engine = server
    }

    /** Keys to a topic a new account registered here: what a machine gets from 'whsp topics key', minus the account's device. */
    suspend fun ownedTopic(http: HttpClient): TopicKeyPair = WebAccount.signUp(http, url, email = "owner${++accounts}@example.com").registeredKeys()

    suspend fun stop() {
        engine?.stopSuspend(gracePeriodMillis = 0, timeoutMillis = 1000)
        engine = null
    }
}

/**
 * Runs [block] against a fresh [LocalRelay], with the HTTP client the CLI uses. A real server, not Ktor's test engine: that has no
 * WebSockets on Kotlin/Native.
 */
fun withRelay(
    clock: Clock = Clock.System,
    config: ServerConfig = ServerConfig(),
    olderThanWebhooks: Boolean = false,
    block: suspend (http: HttpClient, relay: LocalRelay) -> Unit,
) = runBlocking {
    val database = WhspDatabase.inMemory()
    val relay = LocalRelay(database, clock, config, olderThanWebhooks)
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

/** Runs [block] with a new empty directory, deleted with everything in it afterwards. */
inline fun <T> withTempDir(block: (dir: String) -> T): T {
    val dir = makeTempDir()
    try {
        return block(dir)
    } finally {
        deleteRecursively(dir)
    }
}

fun makeTempDir(): String = memScoped {
    val template = "/tmp/whsp-cli-test-XXXXXX".cstr.getPointer(this)
    mkdtemp(template)?.toKString() ?: error("mkdtemp failed")
}

fun deleteRecursively(path: String) {
    val dir = opendir(path)
    if (dir == null) {
        unlink(path)
        return
    }
    try {
        while (true) {
            val name = readdir(dir)?.pointed?.d_name?.toKString() ?: break
            if (name != "." && name != "..") deleteRecursively("$path/$name")
        }
    } finally {
        closedir(dir)
    }
    rmdir(path)
}

/** The permission bits of [path] (`0600` is `384`), or null when there's nothing there. */
fun modeOf(path: String): Int? = memScoped {
    val info = alloc<stat>()
    if (stat(path, info.ptr) != 0) null else info.st_mode.convert<Int>() and "777".toInt(8)
}

fun chmodTo(path: String, octal: String) {
    check(chmod(path, octal.toInt(8).convert()) == 0)
}

/** Reads a small text file whole, for checking what the CLI wrote. */
fun readText(path: String): String {
    val file = fopen(path, "r") ?: error("can't open $path")
    try {
        val out = StringBuilder()
        memScoped {
            val buffer = allocArray<ByteVar>(4096)
            while (fgets(buffer, 4096, file) != null) out.append(buffer.toKString())
        }
        return out.toString()
    } finally {
        fclose(file)
    }
}

fun writeText(path: String, text: String) {
    val file = fopen(path, "w") ?: error("can't open $path")
    try {
        fputs(text, file)
    } finally {
        fclose(file)
    }
}

/** `protocol/test-vectors.json`, found from the working directory up: the vectors every client is checked against. */
fun protocolVectors(): JsonObject = protocolFile("test-vectors.json")

/** A JSON file in `protocol/`, found from the working directory up. */
fun protocolFile(name: String): JsonObject {
    var dir = memScoped {
        val buffer = allocArray<ByteVar>(4096)
        getcwd(buffer, 4096.convert())?.toKString() ?: error("getcwd failed")
    }
    while (modeOf("$dir/settings.gradle.kts") == null) {
        check(dir.contains('/') && dir != "/") { "no settings.gradle.kts above the working directory" }
        dir = dir.substringBeforeLast('/').ifEmpty { "/" }
    }
    return cliJson.parseToJsonElement(readText("$dir/protocol/$name")).jsonObject
}
