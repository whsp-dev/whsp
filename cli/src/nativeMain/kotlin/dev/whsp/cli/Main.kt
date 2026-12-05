package dev.whsp.cli

import dev.whsp.core.NotificationPayload
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayMessage
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.cinterop.toKString
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import platform.posix.exit
import platform.posix.fflush
import platform.posix.getenv
import kotlin.time.Clock

private val cliJson = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
}

fun main(args: Array<String>) {
    if (args.isEmpty() || args.first() in setOf("-h", "--help", "help")) {
        printUsage()
        return
    }

    runBlocking {
        when (val cmd = args[0]) {
            "keygen" -> runKeygen()
            "pub" -> runPub(args.drop(1))
            "sub" -> runSub(args.drop(1))
            else -> {
                println("Unknown command: $cmd\n")
                printUsage()
                exit(1)
            }
        }
    }
}

private suspend fun runKeygen() {
    val kp = WhspCrypto.generateTopicKeyPair()
    println("TOPIC_ID=${kp.topicId}")
    println("WHSP_PUB=${kp.publicKey}")
    println("WHSP_SEC=${kp.privateKey}")
    println()
    println("# Publish (write-only key):")
    println("whsp pub --pub \"${kp.publicKey}\" --title \"Ops\" \"Backup complete\"")
    println()
    println("# Subscribe (read key):")
    println("whsp sub --sec \"${kp.privateKey}\"")
    fflush(null)
}

private suspend fun runPub(args: List<String>) {
    var pub = env("WHSP_PUB")
    var server = env("WHSP_SERVER") ?: WhspProtocol.DEFAULT_SERVER_URL
    var title: String? = null
    var priority = 3
    val messageParts = mutableListOf<String>()

    var idx = 0
    while (idx < args.size) {
        when (val a = args[idx]) {
            "--pub", "-p" -> pub = args.getOrNull(++idx)
            "--server", "-s" -> server = args.getOrNull(++idx) ?: server
            "--title", "-t" -> title = args.getOrNull(++idx)
            "--priority" -> priority = args.getOrNull(++idx)?.toIntOrNull()?.coerceIn(1, 5) ?: 3
            else -> messageParts += a
        }
        idx++
    }

    val pubKey = pub?.takeIf { it.isNotBlank() } ?: fail("Missing --pub <whsp_pub_...> (or WHSP_PUB env var)")
    val body = messageParts.joinToString(" ").trim().takeIf { it.isNotEmpty() }
        ?: fail("Missing notification message body")

    val base = server.trimEnd('/')
    val topicId = WhspCrypto.deriveTopicIdFromPublic(pubKey)
    val payload = NotificationPayload(
        title = title,
        body = body,
        priority = priority,
        sentAtMs = Clock.System.now().toEpochMilliseconds(),
    )
    val ciphertext = WhspCrypto.seal(pubKey, payload)

    val client = buildClient()
    try {
        val resp = client.post("$base/v1/topics/$topicId") {
            contentType(ContentType.Application.Json)
            setBody(PublishEnvelope(ciphertext = ciphertext, priority = priority))
        }
        if (!resp.status.isSuccess()) {
            fail("Publish failed (${resp.status}): ${resp.bodyAsText()}")
        }
        val stored = resp.body<RelayMessage>()
        println("Published sealed message ${stored.id} to topic ${stored.topicId}")
        fflush(null)
    } finally {
        client.close()
    }
}

private suspend fun runSub(args: List<String>) {
    var sec = env("WHSP_SEC")
    var server = env("WHSP_SERVER") ?: WhspProtocol.DEFAULT_SERVER_URL
    var limit: Int? = null

    var idx = 0
    while (idx < args.size) {
        when (args[idx]) {
            "--sec", "-k" -> sec = args.getOrNull(++idx)
            "--server", "-s" -> server = args.getOrNull(++idx) ?: server
            "--once" -> limit = 1
            "--limit" -> limit = args.getOrNull(++idx)?.toIntOrNull()
        }
        idx++
    }

    val secKey = sec?.takeIf { it.isNotBlank() } ?: fail("Missing --sec <whsp_sec_...> (or WHSP_SEC env var)")
    val topicId = WhspCrypto.deriveTopicIdFromSecret(secKey)
    val wsBase = toWsBaseUrl(server.trimEnd('/'))

    val client = buildClient()
    try {
        var count = 0
        client.webSocket("$wsBase/v1/topics/$topicId/ws") {
            for (frame in incoming) {
                if (frame is Frame.Text) {
                    val relay = cliJson.decodeFromString<RelayMessage>(frame.readText())
                    val payload = WhspCrypto.open(secKey, topicId, relay.ciphertext)
                    val prefix = if (!payload.title.isNullOrBlank()) "${payload.title}: " else ""
                    println("[P${payload.priority}] $prefix${payload.body}")
                    fflush(null)
                    count++
                    if (limit != null && count >= limit) {
                        close(CloseReason(CloseReason.Codes.NORMAL, "Limit reached"))
                        break
                    }
                }
            }
        }
    } finally {
        client.close()
    }
}

private fun buildClient(): HttpClient = HttpClient {
    install(ContentNegotiation) {
        json(cliJson)
    }
    install(WebSockets)
}

private fun toWsBaseUrl(httpUrl: String): String = when {
    httpUrl.startsWith("https://") -> "wss://" + httpUrl.removePrefix("https://")
    httpUrl.startsWith("http://") -> "ws://" + httpUrl.removePrefix("http://")
    else -> "wss://$httpUrl"
}

private fun env(name: String): String? = getenv(name)?.toKString()?.ifBlank { null }

private fun fail(message: String): Nothing {
    println("Error: $message")
    fflush(null)
    exit(1)
    error(message)
}

private fun printUsage() {
    println(
        """
        whsp — zero-knowledge E2EE push CLI (https://whsp.dev)

        Usage:
          whsp keygen
          whsp pub --pub <whsp_pub_...> [--server <url>] [--title <title>] [--priority 1..5] <message>
          whsp sub --sec <whsp_sec_...> [--server <url>] [--once | --limit <n>]

        Environment variables:
          WHSP_SERVER   Relay base URL (default: https://whsp.dev)
          WHSP_PUB      Default publish public key (whsp_pub_...)
          WHSP_SEC      Default subscriber secret key (whsp_sec_...)
        """.trimIndent(),
    )
}
