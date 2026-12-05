package dev.whsp.server

import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import platform.posix.mkdir

fun main(args: Array<String>) {
    val config = try {
        ServerConfig.fromEnvironment(args)
    } catch (e: IllegalArgumentException) {
        println("whsp-server: ${e.message}")
        return
    }
    mkdir(config.dataDir, 0x1C0u) // 0700; already there is fine
    val database = WhspDatabase.open(config.dataDir)
    val services = WhspServices(config, database)

    println("whsp-server listening on http://${config.host}:${config.port}")
    println("  data: ${config.dataDir}/whsp.db, sign-up ${if (config.allowSignup) "open" else "closed"}")
    config.webDir?.let { println("  web:  $it") }
    try {
        embeddedServer(CIO, port = config.port, host = config.host) {
            whspModule(services, runReaper = true)
        }.start(wait = true)
    } finally {
        database.close()
    }
}
