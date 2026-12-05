package dev.whsp.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Keypair and deterministic topic identifier for a single whsp channel. */
@Serializable
data class TopicKeyPair(
    val topicId: String,
    val publicKey: String,
    val privateKey: String,
)

/** Decrypted push notification payload (only ever readable by endpoints holding the secret key). */
@Serializable
data class NotificationPayload(
    val title: String? = null,
    val body: String,
    val priority: Int = 3,
    val tags: List<String> = emptyList(),
    @SerialName("click_url") val clickUrl: String? = null,
    @SerialName("sent_at_ms") val sentAtMs: Long? = null,
)

/** Opaque ciphertext envelope sent by publishers to the blind relay. */
@Serializable
data class PublishEnvelope(
    val version: Int = WhspProtocol.VERSION,
    val ciphertext: String,
    @SerialName("ttl_seconds") val ttlSeconds: Int = WhspProtocol.DEFAULT_TTL_SECONDS,
    val priority: Int = 3,
)

/** Opaque message frame stored and broadcast by the blind relay server. */
@Serializable
data class RelayMessage(
    val id: String,
    @SerialName("topic_id") val topicId: String,
    val version: Int = WhspProtocol.VERSION,
    val ciphertext: String,
    @SerialName("created_at_ms") val createdAtMs: Long,
    val priority: Int = 3,
)

/** Standard error response from the relay HTTP API. */
@Serializable
data class RelayError(
    val error: String,
)

/** Simple health check response from `GET /health`. */
@Serializable
data class HealthStatus(
    val status: String,
    val service: String,
)

/** Wire protocol constants and limits shared across relay, CLI, and mobile clients. */
object WhspProtocol {
    const val VERSION: Int = 1
    const val PUB_PREFIX: String = "whsp_pub_"
    const val SEC_PREFIX: String = "whsp_sec_"
    const val DEFAULT_TTL_SECONDS: Int = 86_400
    const val MAX_CIPHERTEXT_CHARS: Int = 65_536
    const val DEFAULT_SERVER_URL: String = "https://whsp.dev"
}
