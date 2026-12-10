package dev.whsp.client

import dev.whsp.core.LiveEvent
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.RelayMessage
import dev.whsp.core.WebhookReceipt
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The relay's topic routes (docs/PROTOCOL.md §3), which need no session: a topic's keys are what let a machine use it. It moves
 * ciphertext and never opens it. Refusals become [ServerRefusal], network failures [Unreachable].
 */
class RelayClient(private val http: HttpClient, private val server: ServerUrl) {
    private val api = Api(http, server)

    suspend fun publish(topicId: String, envelope: PublishEnvelope): RelayMessage = api.decode(
        api.send {
            post(api.url("/v1/topics/$topicId")) { json(whspJson.encodeToString(envelope)) }
        },
    )

    /**
     * Posts a message to a webhook topic's URL, for its [webhookToken], as any app would (docs/PROTOCOL.md §3): the documented JSON,
     * a [body] with its [title] when there's one, at [priority], kept [ttlSeconds] (the server's default when null; one past its
     * longest is shortened to it). The server seals it as it arrives. `404` [ErrorCode.UNKNOWN_TOPIC]
     * for a token that was replaced, `400` [ErrorCode.BAD_PAYLOAD] naming what's wrong. The answer is the stored message's id and
     * when it runs out, as any sender gets.
     */
    suspend fun publishWebhook(webhookToken: String, title: String?, body: String, priority: Int, ttlSeconds: Int? = null): WebhookReceipt {
        val message = buildJsonObject {
            if (title != null) put("title", title)
            put("body", body)
            put("priority", priority)
            if (ttlSeconds != null) put("ttl_seconds", ttlSeconds)
        }
        return api.decode(api.send { post(api.url("/v1/hook/$webhookToken")) { json(message.toString()) } })
    }

    /** Stored messages after [since], oldest first. */
    suspend fun history(topicId: String, since: String? = null): List<RelayMessage> = api.decode(
        api.send {
            get(api.url("/v1/topics/$topicId/messages")) {
                timed()
                since?.let { parameter("since", it) }
            }
        },
    )

    /** Deletes a stored message with the [token] of the account holding the topic; false when the relay no longer has it. */
    suspend fun delete(topicId: String, messageId: String, token: String): Boolean {
        val answer = api.send { delete(api.url("/v1/topics/$topicId/messages/$messageId")) { bearer(token) } }
        if (answer.status == HttpStatusCode.NotFound) return false
        api.check(answer)
        return true
    }

    /**
     * Follows the topic on one connection: [TopicFrame.Open] once the server accepts it, then each frame, the stored messages after
     * [since] first and live ones after. It ends when the server closes the connection, and closes it when the collector stops. A
     * topic the relay refuses (closed with `1008` and an error code) throws that refusal: retrying it would never help. One frame is
     * read for each one collected.
     */
    fun follow(topicId: String, since: String? = null): Flow<TopicFrame> = channelFlow {
        val frames = this
        var refused: CloseReason? = null
        api.call {
            http.webSocket(server.ws + "/v1/topics/$topicId/ws", request = { since?.let { parameter("since", it) } }) {
                frames.send(TopicFrame.Open)
                for (frame in incoming) {
                    if (frame is Frame.Text) frames.send(TopicFrame.of(frame.readText()))
                }
                val ending = closeReason.await()
                socketLog.d { "topic socket closed: ${ending?.code ?: "no close frame"} ${ending?.message.orEmpty()}" }
                refused = ending?.takeIf { it.knownReason == CloseReason.Codes.VIOLATED_POLICY }
            }
        }
        refused?.let { throw topicRefusal(it.message) }
    }.buffer(Channel.RENDEZVOUS)

    private fun topicRefusal(code: String) = when (code) {
        ErrorCode.UNKNOWN_TOPIC ->
            ServerRefusal(HttpStatusCode.NotFound.value, code, "No account holds this topic: topics are made while signed in")
        ErrorCode.UPDATE_REQUIRED -> socketRefusal(code, server)
        else -> ServerRefusal(HttpStatusCode.BadRequest.value, code, "the relay refused this topic")
    }
}

/** What following a topic yields ([RelayClient.follow]). */
sealed interface TopicFrame {
    /** The server accepted the connection. */
    data object Open : TopicFrame

    /** An event the relay sent: a [RelayMessage], or another [LiveEvent] such as `removed`. */
    data class Event(val event: LiveEvent) : TopicFrame

    /** An event of a `type` this client doesn't know, which a newer server may send: skip it. */
    data object UnknownEvent : TopicFrame

    /** A frame that isn't a relay event at all. */
    data object Malformed : TopicFrame

    companion object {
        /** The frame [text] is. */
        fun of(text: String): TopicFrame = try {
            Event(whspJson.decodeFromString(LiveEvent.serializer(), text))
        } catch (_: SerializationException) {
            // Not dropped: told apart, for the caller to skip or say.
            if (isEvent(text)) UnknownEvent else Malformed
        } catch (_: IllegalArgumentException) {
            Malformed
        }

        /** Whether [text] is an event, of a `type` this client may not know. */
        private fun isEvent(text: String): Boolean = try {
            whspJson.parseToJsonElement(text).jsonObject["type"]?.jsonPrimitive?.isString == true
        } catch (_: SerializationException) {
            // Not JSON, or not an object: the answer is no.
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }
}
