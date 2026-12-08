package dev.whsp.cli

import dev.whsp.client.whspHttpClient
import dev.whsp.core.ClientPlatform
import dev.whsp.core.WhspClient
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.set
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import platform.posix.getenv
import platform.posix.gethostname
import platform.posix.localtime_r
import platform.posix.strftime
import platform.posix.time_tVar
import platform.posix.tm
import kotlin.system.exitProcess
import kotlin.time.Clock

fun main(args: Array<String>) {
    val env = { name: String -> getenv(name)?.toKString() }
    startLogging(env, StdConsole)
    val code = runBlocking {
        whspHttpClient(clientFor(args.toList())).use { http ->
            Cli(
                http = http,
                env = env,
                input = StdInput,
                console = StdConsole,
                nowMs = { Clock.System.now().toEpochMilliseconds() },
                formatTime = ::localTime,
                sleep = { delay(it) },
                browser = SystemBrowser,
                hostName = hostName(),
                upgradeAdvice = { upgradeAdvice(SystemInstallFiles) },
            ).run(args.toList())
        }
    }
    exitProcess(code)
}

/**
 * What this run names itself on the wire: `whsp bridge` is its own platform, released as an image with a minimum of its own; every
 * other command is the CLI.
 */
internal fun clientFor(args: List<String>): WhspClient = WhspClient(if (args.firstOrNull() == "bridge") ClientPlatform.BRIDGE else ClientPlatform.CLI, VERSION)

/** `2026-12-05 16:49:03` in this machine's time zone. */
private fun localTime(epochMs: Long): String = memScoped {
    val seconds = alloc<time_tVar>().apply { value = (epochMs / 1000).convert() }
    val fields = alloc<tm>()
    localtime_r(seconds.ptr, fields.ptr)
    val buffer = allocArray<ByteVar>(TIME_BUFFER)
    strftime(buffer, TIME_BUFFER.convert(), "%Y-%m-%d %H:%M:%S", fields.ptr)
    buffer.toKString()
}

/** This machine's name, the default name of a device `whsp login` signs in; empty if it has none. */
private fun hostName(): String = memScoped {
    val buffer = allocArray<ByteVar>(HOST_BUFFER)
    if (gethostname(buffer, HOST_BUFFER.convert()) != 0) return ""
    buffer[HOST_BUFFER - 1] = 0
    buffer.toKString().removeSuffix(".local")
}

private const val TIME_BUFFER = 32
private const val HOST_BUFFER = 256
