package dev.whsp.server

import dev.whsp.core.HealthStatus
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayError
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

val whspJson: Json = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
}

/** Configures the blind relay HTTP + WebSocket routes on a Ktor [Application]. */
fun Application.whspModule(store: RelayStore = RelayStore()) {
    install(ContentNegotiation) {
        json(whspJson)
    }
    install(WebSockets)
    install(StatusPages) {
        exception<Throwable> { call, cause ->
            call.respond(
                HttpStatusCode.BadRequest,
                RelayError(cause.message ?: "Bad request"),
            )
        }
    }

    routing {
        get("/health") {
            call.respond(HttpStatusCode.OK, HealthStatus(status = "ok", service = "whsp"))
        }

        post("/v1/topics/{topicId}") {
            val topicId = call.parameters["topicId"].orEmpty()
            if (!WhspCrypto.isValidTopicId(topicId)) {
                call.respond(HttpStatusCode.BadRequest, RelayError("Invalid topic_id format"))
                return@post
            }

            val envelope = call.receive<PublishEnvelope>()
            if (envelope.version != WhspProtocol.VERSION) {
                call.respond(HttpStatusCode.BadRequest, RelayError("Unsupported protocol version: ${envelope.version}"))
                return@post
            }
            if (envelope.ciphertext.isBlank()) {
                call.respond(HttpStatusCode.BadRequest, RelayError("Empty ciphertext"))
                return@post
            }
            if (envelope.ciphertext.length > WhspProtocol.MAX_CIPHERTEXT_CHARS) {
                call.respond(HttpStatusCode.PayloadTooLarge, RelayError("Ciphertext exceeds 64 KB limit"))
                return@post
            }

            val stored = store.publish(topicId, envelope)
            call.respond(HttpStatusCode.Accepted, stored)
        }

        get("/v1/topics/{topicId}/messages") {
            val topicId = call.parameters["topicId"].orEmpty()
            if (!WhspCrypto.isValidTopicId(topicId)) {
                call.respond(HttpStatusCode.BadRequest, RelayError("Invalid topic_id format"))
                return@get
            }
            val since = call.request.queryParameters["since"]
            call.respond(HttpStatusCode.OK, store.history(topicId, since))
        }

        webSocket("/v1/topics/{topicId}/ws") {
            val topicId = call.parameters["topicId"].orEmpty()
            if (!WhspCrypto.isValidTopicId(topicId)) {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Invalid topic_id"))
                return@webSocket
            }
            val since = call.request.queryParameters["since"]
            val (replay, feed) = store.subscribe(topicId, since)
            val seen = HashSet<String>(replay.size + 16)

            for (msg in replay) {
                if (seen.add(msg.id)) {
                    send(Frame.Text(whspJson.encodeToString(msg)))
                }
            }

            val senderJob = launch {
                feed.collect { msg ->
                    if (seen.add(msg.id)) {
                        send(Frame.Text(whspJson.encodeToString(msg)))
                    }
                }
            }

            try {
                for (frame in incoming) {
                    if (frame is Frame.Close) break
                }
            } finally {
                senderJob.cancel()
            }
        }
    }
}
