package dev.whsp.server

import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import kotlinx.cinterop.toKString
import platform.posix.getenv

fun main(args: Array<String>) {
    var host = getenv("WHSP_HOST")?.toKString()?.ifBlank { null } ?: "127.0.0.1"
    var port = getenv("WHSP_PORT")?.toKString()?.toIntOrNull() ?: 8080

    var idx = 0
    while (idx < args.size) {
        when (args[idx]) {
            "--host" -> if (idx + 1 < args.size) host = args[++idx]
            "--port" -> if (idx + 1 < args.size) port = args[++idx].toIntOrNull() ?: port
        }
        idx++
    }

    val store = RelayStore()
    println("whsp-server listening on http://$host:$port")
    embeddedServer(CIO, port = port, host = host) {
        whspModule(store)
    }.start(wait = true)
}
