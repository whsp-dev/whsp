package dev.whsp.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

// protocol/test-vectors.json, the contract every client is checked against: its shape, and the checks each Kotlin target runs on
// it (the JVM in jvmTest, Android on the JVM and on a device). Writing new vectors is jvmTest's alone.

private val vectorJson = Json { encodeDefaults = true }

@Serializable
data class WhspTestVectors(
    val version: Int,
    @SerialName("topic_vector") val topicVector: TopicVector,
    @SerialName("account_vector") val accountVector: AccountVector,
    @SerialName("pairing_vector") val pairingVector: PairingVector,
    @SerialName("unknown_fields_vector") val unknownFieldsVector: UnknownFieldsVector,
    @SerialName("newer_vault_vector") val newerVaultVector: NewerVaultVector,
    @SerialName("unknown_payload_vector") val unknownPayloadVector: UnknownPayloadVector,
    @SerialName("device_name_vector") val deviceNameVector: DeviceNameVector,
    @SerialName("webhook_payload_vector") val webhookPayloadVector: WebhookPayloadVector,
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
 * A device's [name] sealed under the account vector's `vault_data_key` for [deviceId] (docs/PROTOCOL.md §4, Devices): every client
 * opens [sealedName] to [name], and fails to open it for any other device id.
 */
@Serializable
data class DeviceNameVector(@SerialName("device_id") val deviceId: String, val name: String, @SerialName("sealed_name") val sealedName: String)

/**
 * A notification the server sealed on arrival at a webhook topic (docs/PROTOCOL.md §2), sealed to the topic vector's key: its
 * payload carries `via: "webhook"`, which every client opens and keeps (to say how the message came).
 */
@Serializable
data class WebhookPayloadVector(val payload: NotificationPayload, val ciphertext: String)

/** Checks the vectors [json] holds open and derive exactly as written, on this platform's crypto. */
suspend fun verifyTestVectors(json: String) {
    val vectors = vectorJson.decodeFromString<WhspTestVectors>(json)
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

    val webhook = vectors.webhookPayloadVector
    assertEquals(NotificationPayload.VIA_WEBHOOK, webhook.payload.via)
    assertEquals(webhook.payload, WhspCrypto.open(topic.keypair.privateKey, topic.keypair.topicId, webhook.ciphertext))

    val deviceName = vectors.deviceNameVector
    assertEquals(deviceName.name, WhspAccountCrypto.openDeviceName(vaultDataKey, deviceName.deviceId, deviceName.sealedName))
    assertFailsWith<Throwable>("a name opens only for the device it was sealed for") {
        WhspAccountCrypto.openDeviceName(vaultDataKey, deviceName.deviceId + "x", deviceName.sealedName)
    }
}
