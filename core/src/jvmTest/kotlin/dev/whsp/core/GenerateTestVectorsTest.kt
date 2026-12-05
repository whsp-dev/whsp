package dev.whsp.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

@Serializable
data class WhspTestVectors(
    val version: Int,
    @SerialName("topic_vector") val topicVector: TopicVector,
    @SerialName("account_vector") val accountVector: AccountVector,
    @SerialName("pairing_vector") val pairingVector: PairingVector,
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
    }

    private suspend fun newVectors(): WhspTestVectors {
        val topic = newTopicVector()
        val account = newAccountVector(topic.keypair)
        return WhspTestVectors(WhspProtocol.VERSION, topic, account, newPairingVector(account.vaultDataKey))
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
}
