package dev.whsp.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

@Serializable
data class WhspTestVectors(
    val version: Int,
    @SerialName("topic_vector") val topicVector: TopicVector,
    @SerialName("account_vector") val accountVector: AccountVector,
    @SerialName("pairing_vector") val pairingVector: PairingVector,
    @SerialName("unknown_fields_vector") val unknownFieldsVector: UnknownFieldsVector,
    @SerialName("newer_vault_vector") val newerVaultVector: NewerVaultVector,
    @SerialName("unknown_payload_vector") val unknownPayloadVector: UnknownPayloadVector,
)

@Serializable
data class TopicVector(val keypair: TopicKeyPair, val payload: NotificationPayload, val ciphertext: String)

@Serializable
data class AccountVector(
    val email: String,
    val password: String,
    val iterations: Int,
    @SerialName("auth_key") val authKey: String,
    @SerialName("password_unlock_key") val passwordUnlockKey: String,
    @SerialName("recovery_key") val recoveryKey: String,
    @SerialName("recovery_auth_key") val recoveryAuthKey: String,
    @SerialName("recovery_unlock_key") val recoveryUnlockKey: String,
    @SerialName("vault_data_key") val vaultDataKey: String,
    @SerialName("password_wrapped_key") val passwordWrappedKey: String,
    @SerialName("recovery_wrapped_key") val recoveryWrappedKey: String,
    val vault: TopicVault,
    @SerialName("encrypted_vault") val encryptedVault: String,
)

@Serializable
data class PairingVector(
    @SerialName("user_code") val userCode: String,
    val keypair: PairingKeyPair,
    val bundle: DeviceBundlePayload,
    @SerialName("sealed_bundle") val sealedBundle: String,
)

/**
 * A vault as a newer client might write it, with fields this version doesn't know (top level and per topic), encrypted under the
 * account vector's `vault_data_key`. [vault] is the JSON exactly as encrypted, [knownVault] what a client reads from it. Every
 * client must open it to the same JSON and write those fields back when it changes the vault (docs/PROTOCOL.md §4).
 */
@Serializable
data class UnknownFieldsVector(
    val vault: JsonObject,
    @SerialName("known_vault") val knownVault: TopicVault,
    @SerialName("encrypted_vault") val encryptedVault: String,
)

/**
 * A vault a newer client wrote, its `version` one past [WhspProtocol.VAULT_VERSION], encrypted under the account vector's
 * `vault_data_key`. [vault] is the JSON exactly as encrypted, [knownVault] what a client reads from it. Every client must open it
 * and read its topics, and refuse to encrypt it again: a newer vault is read, never written (docs/PROTOCOL.md §4).
 */
@Serializable
data class NewerVaultVector(
    val vault: JsonObject,
    @SerialName("known_vault") val knownVault: TopicVault,
    @SerialName("encrypted_vault") val encryptedVault: String,
)

/**
 * A notification sealed to the topic vector's key whose payload carries fields no client knows yet (an `attachments` list, a
 * number), as a later version might send. [payloadJson] is the JSON exactly as sealed, [payload] what a client reads from it:
 * every client opens it, keeps the known fields and ignores the rest, never an error (docs/PROTOCOL.md §2).
 */
@Serializable
data class UnknownPayloadVector(@SerialName("payload_json") val payloadJson: JsonObject, val payload: NotificationPayload, val ciphertext: String)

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
        verify(prettyJson.decodeFromString<WhspTestVectors>(vectorFile.readText()))
    }

    private suspend fun verify(vectors: WhspTestVectors) {
        assertEquals(WhspProtocol.VERSION, vectors.version)

        val topic = vectors.topicVector
        assertEquals(topic.keypair.topicId, WhspCrypto.deriveTopicIdFromPublic(topic.keypair.publicKey))
        assertEquals(topic.payload, WhspCrypto.open(topic.keypair.privateKey, topic.keypair.topicId, topic.ciphertext))

        val acct = vectors.accountVector
        val master = WhspAccountCrypto.deriveMasterKeys(acct.email, acct.password, acct.iterations)
        assertEquals(acct.authKey, master.authKey)
        assertEquals(acct.passwordUnlockKey, WhspAccountCrypto.encodeKeyBase64Url(master.passwordUnlockKey))
        val rec = WhspAccountCrypto.deriveRecoveryKeys(acct.recoveryKey)
        assertEquals(acct.recoveryAuthKey, rec.recoveryAuthKey)
        assertEquals(acct.recoveryUnlockKey, WhspAccountCrypto.encodeKeyBase64Url(rec.recoveryUnlockKey))
        val vaultDataKey = WhspAccountCrypto.decodeKeyBase64Url(acct.vaultDataKey)
        assertContentEquals(vaultDataKey, WhspAccountCrypto.unwrapVaultDataKey(master.passwordUnlockKey, acct.passwordWrappedKey, "password"))
        assertContentEquals(vaultDataKey, WhspAccountCrypto.unwrapVaultDataKey(rec.recoveryUnlockKey, acct.recoveryWrappedKey, "recovery"))
        assertEquals(acct.vault, WhspAccountCrypto.decryptVault(vaultDataKey, acct.encryptedVault))

        val pairing = vectors.pairingVector
        assertEquals(pairing.bundle, WhspAccountCrypto.openDeviceBundle(pairing.keypair.privateKey, pairing.userCode, pairing.sealedBundle))

        val unknown = vectors.unknownFieldsVector
        val opened = WhspAccountCrypto.decryptVaultJson(vaultDataKey, unknown.encryptedVault)
        assertEquals(unknown.vault, opened)
        assertEquals(unknown.knownVault, WhspAccountCrypto.decryptVault(vaultDataKey, unknown.encryptedVault))
        val resealed = WhspAccountCrypto.encryptVaultJson(vaultDataKey, opened)
        assertEquals(unknown.vault, WhspAccountCrypto.decryptVaultJson(vaultDataKey, resealed), "written back as read")

        val newer = vectors.newerVaultVector
        assertEquals(WhspProtocol.VAULT_VERSION + 1, newer.knownVault.version)
        val newerOpened = WhspAccountCrypto.decryptVaultJson(vaultDataKey, newer.encryptedVault)
        assertEquals(newer.vault, newerOpened)
        val newerKnown = WhspAccountCrypto.decryptVault(vaultDataKey, newer.encryptedVault)
        assertEquals(newer.knownVault, newerKnown)
        assertFalse(newerKnown.isEditable, "a newer vault is read, never written")
        assertFailsWith<NewerVaultException> { WhspAccountCrypto.encryptVaultJson(vaultDataKey, newerOpened) }
        assertFailsWith<NewerVaultException> { WhspAccountCrypto.encryptVault(vaultDataKey, newerKnown) }

        val unknownPayload = vectors.unknownPayloadVector
        assertEquals(unknownPayload.payload, WhspCrypto.open(topic.keypair.privateKey, topic.keypair.topicId, unknownPayload.ciphertext))
    }

    private suspend fun newVectors(): WhspTestVectors {
        val topic = newTopicVector()
        val account = newAccountVector(topic.keypair)
        val vaultDataKey = WhspAccountCrypto.decodeKeyBase64Url(account.vaultDataKey)
        val unknown = newUnknownFieldsVector(topic.keypair, vaultDataKey)
        val newer = newNewerVaultVector(topic.keypair, vaultDataKey)
        val payload = newUnknownPayloadVector(topic.keypair)
        return WhspTestVectors(WhspProtocol.VERSION, topic, account, newPairingVector(account.vaultDataKey), unknown, newer, payload)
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
