package dev.whsp.cli

import io.ktor.client.HttpClient
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import platform.posix.getenv
import platform.posix.localtime_r
import platform.posix.strftime
import platform.posix.time_tVar
import platform.posix.tm
import kotlin.system.exitProcess
import kotlin.time.Clock

fun main(args: Array<String>) {
    val code = runBlocking {
        HttpClient { configureWhsp() }.use { http ->
            Cli(
                http = http,
                env = { getenv(it)?.toKString() },
                input = StdInput,
                console = StdConsole,
                nowMs = { Clock.System.now().toEpochMilliseconds() },
                formatTime = ::localTime,
                sleep = { delay(it) },
            ).run(args.toList())
        }
    }
    exitProcess(code)
}

/** `2026-12-05 16:49:03` in this machine's time zone. */
private fun localTime(epochMs: Long): String = memScoped {
    val seconds = alloc<time_tVar>().apply { value = (epochMs / 1000).convert() }
    val fields = alloc<tm>()
    localtime_r(seconds.ptr, fields.ptr)
    val buffer = allocArray<ByteVar>(TIME_BUFFER)
    strftime(buffer, TIME_BUFFER.convert(), "%Y-%m-%d %H:%M:%S", fields.ptr)
    buffer.toKString()
}

private const val TIME_BUFFER = 32
