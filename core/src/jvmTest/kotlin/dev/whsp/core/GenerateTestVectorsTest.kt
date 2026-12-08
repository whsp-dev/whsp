package dev.whsp.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.io.File
import kotlin.test.Test

/**
 * `protocol/test-vectors.json` is the contract every client (Kotlin, WebCrypto, later Swift) is checked against. It holds random keys,
 * so it is written only when asked (`WHSP_UPDATE_VECTORS=1`), never as a side effect of a test run; otherwise Kotlin checks the
 * committed file still opens and derives exactly as written.
 */
class GenerateTestVectorsTest {
    private val prettyJson = Json {
        encodeDefaults = true
        prettyPrint = true
    }

    private val vectorFile: File by lazy {
        val root = generateSequence(File(".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").exists() }
            ?: error("Could not find project root")
        File(root, "protocol/test-vectors.json")
    }

    @Test
    fun `the committed test vectors open and derive in kotlin`() = runTest {
        if (System.getenv("WHSP_UPDATE_VECTORS") == "1") {
            vectorFile.parentFile.mkdirs()
            vectorFile.writeText(prettyJson.encodeToString(newVectors()) + "\n")
        }
        verifyTestVectors(vectorFile.readText())
    }

    private suspend fun newVectors(): WhspTestVectors {
        val topic = newTopicVector()
        val account = newAccountVector(topic.keypair)
        val vaultDataKey = WhspAccountCrypto.decodeKeyBase64Url(account.vaultDataKey)
        val unknown = newUnknownFieldsVector(topic.keypair, vaultDataKey)
        val newer = newNewerVaultVector(topic.keypair, vaultDataKey)
        val payload = newUnknownPayloadVector(topic.keypair)
        val deviceName = newDeviceNameVector(vaultDataKey)
        val webhook = newWebhookPayloadVector(topic.keypair)
        return WhspTestVectors(WhspProtocol.VERSION, topic, account, newPairingVector(account.vaultDataKey), unknown, newer, payload, deviceName, webhook)
    }

    /** What the server seals for a webhook post: the parser's own output, so the vector is what a real one looks like. */
    private suspend fun newWebhookPayloadVector(kp: TopicKeyPair): WebhookPayloadVector {
        val body = """{"title":"Front door opened","body":"Opened at 21:04, nobody home","priority":4,"tags":["door"]}"""
        val payload = WebhookPayload.parse(body.encodeToByteArray(), "application/json", 1_796_472_555_000L).payload
        return WebhookPayloadVector(payload, WhspCrypto.seal(kp.publicKey, payload))
    }

    /** A name with letters outside ASCII, so a client that seals UTF-16 or Latin-1 instead of UTF-8 fails. */
    private suspend fun newDeviceNameVector(vaultDataKey: ByteArray): DeviceNameVector {
        val deviceId = "3f9c2a7be41d4c0e8a5b6d1f0e2c9a47"
        val name = "Zoë's Pixel 9 — 工作"
        return DeviceNameVector(deviceId, name, WhspAccountCrypto.sealDeviceName(vaultDataKey, deviceId, name))
    }

    private suspend fun newTopicVector(): TopicVector {
        val kp = WhspCrypto.generateTopicKeyPair()
        val payload = NotificationPayload(
            title = "Deploy Complete",
            body = "api-eu-west rollout #418 succeeded",
            priority = 4,
            tags = listOf("deploy", "prod"),
            clickUrl = "https://whsp.dev/docs",
            actions = listOf(
                NotificationAction("View Release", "https://whsp.dev/docs#release"),
                NotificationAction("Rollback", "https://whsp.dev/docs#rollback"),
            ),
            sentAtMs = 1_796_472_000_000L,
        )
        return TopicVector(kp, payload, WhspCrypto.seal(kp.publicKey, payload))
    }

    private suspend fun newAccountVector(kp: TopicKeyPair): AccountVector {
        val email = "  Alice@Whsp.Dev  "
        val password = "correct-horse-battery-staple"
        val master = WhspAccountCrypto.deriveMasterKeys(email, password, WhspProtocol.PBKDF2_ITERATIONS)
        val recoveryKey = WhspAccountCrypto.generateRecoveryKey()
        val rec = WhspAccountCrypto.deriveRecoveryKeys(recoveryKey)
        val vaultDataKey = WhspAccountCrypto.generateVaultDataKey()
        val vault = TopicVault(
            updatedAtMs = 1_796_472_111_000L,
            topics = listOf(VaultTopic(kp.topicId, "prod-deploys", "rocket", kp.publicKey, kp.privateKey, 1_796_472_000_000L)),
        )
        return AccountVector(
            email = email,
            password = password,
            iterations = WhspProtocol.PBKDF2_ITERATIONS,
            authKey = master.authKey,
            passwordUnlockKey = WhspAccountCrypto.encodeKeyBase64Url(master.passwordUnlockKey),
            recoveryKey = recoveryKey,
            recoveryAuthKey = rec.recoveryAuthKey,
            recoveryUnlockKey = WhspAccountCrypto.encodeKeyBase64Url(rec.recoveryUnlockKey),
            vaultDataKey = WhspAccountCrypto.encodeKeyBase64Url(vaultDataKey),
            passwordWrappedKey = WhspAccountCrypto.wrapVaultDataKey(master.passwordUnlockKey, vaultDataKey, "password"),
            recoveryWrappedKey = WhspAccountCrypto.wrapVaultDataKey(rec.recoveryUnlockKey, vaultDataKey, "recovery"),
            vault = vault,
            encryptedVault = WhspAccountCrypto.encryptVault(vaultDataKey, vault),
        )
    }

    private suspend fun newPairingVector(vaultDataKey: String): PairingVector {
        val pairKp = WhspAccountCrypto.generatePairingKeyPair()
        val bundle = DeviceBundlePayload(
            accountId = "acct_vector_01",
            email = "alice@whsp.dev",
            token = "whsp_tok_vector_01",
            vaultDataKey = vaultDataKey,
        )
        return PairingVector("WHSP-2026", pairKp, bundle, WhspAccountCrypto.sealDeviceBundle(pairKp.publicKey, "WHSP-2026", bundle))
    }

    private suspend fun newUnknownFieldsVector(kp: TopicKeyPair, vaultDataKey: ByteArray): UnknownFieldsVector {
        // Unknown fields between known ones, of every JSON kind; no integer-like keys, which JavaScript objects reorder.
        val vault = Json.parseToJsonElement(
            """
            {"version":1,"theme":"paper","updated_at_ms":1796472222000,"topics":[{"topic_id":"${kp.topicId}","name":"prod-deploys",
            "color":"#ff0000","icon":"rocket","public_key":"${kp.publicKey}","private_key":"${kp.privateKey}",
            "created_at_ms":1796472000000,"muted":true,"sound":{"name":"chime","volume":0.5},"labels":["prod",null,true]}],
            "devices":[{"name":"laptop","last_seen_at_ms":1796472111000}],"retired_at_ms":null}
            """.trimIndent().replace("\n", ""),
        ).jsonObject
        val known = TopicVault(
            updatedAtMs = 1_796_472_222_000L,
            topics = listOf(VaultTopic(kp.topicId, "prod-deploys", "rocket", kp.publicKey, kp.privateKey, 1_796_472_000_000L, muted = true)),
        )
        return UnknownFieldsVector(vault, known, WhspAccountCrypto.encryptVaultJson(vaultDataKey, vault))
    }

    private suspend fun newNewerVaultVector(kp: TopicKeyPair, vaultDataKey: ByteArray): NewerVaultVector {
        val version = WhspProtocol.VAULT_VERSION + 1
        val vault = Json.parseToJsonElement(
            """
            {"version":$version,"updated_at_ms":1796472333000,"topics":[{"topic_id":"${kp.topicId}","name":"prod-deploys","icon":"rocket",
            "public_key":"${kp.publicKey}","private_key":"${kp.privateKey}","created_at_ms":1796472000000,"muted":false,
            "schedule":{"quiet_from":"22:00","quiet_to":"07:00"}}],"folders":[{"name":"work","topic_ids":["${kp.topicId}"]}]}
            """.trimIndent().replace("\n", ""),
        ).jsonObject
        val known = TopicVault(
            version = version,
            updatedAtMs = 1_796_472_333_000L,
            topics = listOf(VaultTopic(kp.topicId, "prod-deploys", "rocket", kp.publicKey, kp.privateKey, 1_796_472_000_000L)),
        )
        // encryptVaultJson refuses a vault newer than it knows, which is the point: the vector is sealed below that check.
        return NewerVaultVector(vault, known, WhspAccountCrypto.sealVault(vaultDataKey, vault.toString()))
    }

    private suspend fun newUnknownPayloadVector(kp: TopicKeyPair): UnknownPayloadVector {
        // Unknown fields between known ones: a list of objects, as attachments might be, and a scalar.
        val payloadJson = Json.parseToJsonElement(
            """
            {"title":"Backup","future":1,"body":"nightly backup finished","priority":3,"tags":["backup"],"attachments":[{"url":
            "https://example.com/a","key":"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA","name":"a.txt","size":3}],"click_url":null,
            "actions":[],"sent_at_ms":1796472444000}
            """.trimIndent().replace("\n", ""),
        ).jsonObject
        val payload = NotificationPayload(title = "Backup", body = "nightly backup finished", tags = listOf("backup"), sentAtMs = 1_796_472_444_000L)
        return UnknownPayloadVector(payloadJson, payload, WhspCrypto.sealText(kp.publicKey, payloadJson.toString()))
    }
}
