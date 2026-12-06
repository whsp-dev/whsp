package dev.whsp.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.File
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Writes a push as the server sends one to an iPhone (docs/PROTOCOL.md §4, Push), for `xcrun simctl push` to deliver to the app's
 * Notification Service Extension on a simulator (docs/IOS.md §1, On a simulator), where no real push arrives. Only when asked:
 * `WHSP_SAMPLE_PUSH` names the file to write, `WHSP_SAMPLE_PUSH_KEYS` the device's registered push keys as `p256dh:auth`, and
 * `WHSP_SAMPLE_PUSH_PAYLOAD` what goes inside the encryption (a `WebPushPayload`'s JSON, or anything else to see what the
 * extension makes of it). `WHSP_SAMPLE_PUSH_PRIORITY` is the message's priority, 3 when absent. Otherwise it only checks its
 * own sample opens.
 */
class SamplePushTest {
    private val base64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    @Test
    fun `a sample push opens with the keys it was made for and is written when asked`() = runTest {
        val keys = PushCrypto.generateKeys()
        val sample = WebPushPayload(messageCount = 1, topicId = "sample-topic-0000")
        val made = apnsPayload(Json.encodeToString(WebPushPayload.serializer(), sample), keys.publicKey, keys.authSecret, priority = 3)
        val blob = Json.parseToJsonElement(made).jsonObject.getValue("whsp").jsonPrimitive.content
        val opened = PushCrypto.decrypt(base64Url.decode(blob), keys).decodeToString()
        assertEquals(sample, Json.decodeFromString(WebPushPayload.serializer(), opened))

        val file = System.getenv("WHSP_SAMPLE_PUSH") ?: return@runTest
        val (p256dh, auth) = requireNotNull(System.getenv("WHSP_SAMPLE_PUSH_KEYS")) { "WHSP_SAMPLE_PUSH_KEYS is the device's p256dh:auth" }.split(':')
        val payload = requireNotNull(System.getenv("WHSP_SAMPLE_PUSH_PAYLOAD")) { "WHSP_SAMPLE_PUSH_PAYLOAD is what the push carries" }
        val priority = System.getenv("WHSP_SAMPLE_PUSH_PRIORITY")?.toInt() ?: 3
        File(file).writeText(apnsPayload(payload, base64Url.decode(p256dh), base64Url.decode(auth), priority) + "\n")
    }

    /** The APNs body for [plaintext], encrypted for a device and padded to one size, with what a message of [priority] gets. */
    private suspend fun apnsPayload(plaintext: String, publicKey: ByteArray, authSecret: ByteArray, priority: Int): String {
        val text = plaintext.encodeToByteArray()
        val record = text + byteArrayOf(2) + ByteArray(BODY_BYTES - HEADER_BYTES - TAG_BYTES - 1 - text.size)
        val blob = base64Url.encode(pushEncrypt(record, publicKey, authSecret))
        return buildJsonObject {
            putJsonObject("aps") {
                putJsonObject("alert") { put("loc-key", "push_placeholder") }
                put("mutable-content", 1)
                put(
                    "interruption-level",
                    when {
                        priority >= 4 -> "time-sensitive"
                        priority >= 2 -> "active"
                        else -> "passive"
                    },
                )
                if (priority >= 3) put("sound", "default")
            }
            put("whsp", blob)
        }.toString()
    }

    private companion object {
        // This sample's own size: every body the same length, whatever it holds, well inside APNs's 4 KB.
        const val BODY_BYTES = 2048
        const val HEADER_BYTES = 86
        const val TAG_BYTES = 16
    }
}
