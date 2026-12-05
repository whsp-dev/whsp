package dev.whsp.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

@Serializable
data class WhspTestVectors(
    val version: Int,
    @SerialName("topic_vector") val topicVector: TopicVector,
    @SerialName("account_vector") val accountVector: AccountVector,
    @SerialName("pairing_vector") val pairingVector: PairingVector,
)

@Serializable
data class TopicVector(
    val keypair: TopicKeyPair,
    val payload: NotificationPayload,
    val ciphertext: String,
)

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

class GenerateTestVectorsTest {
    private val prettyJson = Json {
        encodeDefaults = true
        prettyPrint = true
    }

    @Test
    fun writeAndVerifyCrossPlatformTestVectors() = runTest {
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
        val sealedMsg = WhspCrypto.seal(kp.publicKey, payload)
        assertEquals(payload, WhspCrypto.open(kp.privateKey, kp.topicId, sealedMsg))

        val email = "  Alice@Whsp.Dev  "
        val password = "correct-horse-battery-staple"
        val master = WhspAccountCrypto.deriveMasterKeys(email, password, WhspProtocol.PBKDF2_ITERATIONS)
        val recoveryKey = WhspAccountCrypto.generateRecoveryKey()
        val recKeys = WhspAccountCrypto.deriveRecoveryKeys(recoveryKey)
        val vaultDataKey = WhspAccountCrypto.generateVaultDataKey()
        val pwWrapped = WhspAccountCrypto.wrapVaultDataKey(master.passwordUnlockKey, vaultDataKey, "password")
        val recWrapped = WhspAccountCrypto.wrapVaultDataKey(recKeys.recoveryUnlockKey, vaultDataKey, "recovery")
        val vault = TopicVault(
            updatedAtMs = 1_796_472_111_000L,
            topics = listOf(
                VaultTopic(
                    topicId = kp.topicId,
                    name = "prod-deploys",
                    icon = "rocket",
                    publicKey = kp.publicKey,
                    privateKey = kp.privateKey,
                    createdAtMs = 1_796_472_000_000L,
                ),
            ),
        )
        val encryptedVault = WhspAccountCrypto.encryptVault(vaultDataKey, vault)

        val pairKp = WhspAccountCrypto.generatePairingKeyPair()
        val bundle = DeviceBundlePayload(
            accountId = "acct_vector_01",
            email = "alice@whsp.dev",
            token = "whsp_tok_vector_01",
            vaultDataKey = WhspAccountCrypto.encodeKeyBase64Url(vaultDataKey),
        )
        val sealedBundle = WhspAccountCrypto.sealDeviceBundle(pairKp.publicKey, "WHSP-2026", bundle)

        val vectors = WhspTestVectors(
            version = WhspProtocol.VERSION,
            topicVector = TopicVector(kp, payload, sealedMsg),
            accountVector = AccountVector(
                email = email,
                password = password,
                iterations = WhspProtocol.PBKDF2_ITERATIONS,
                authKey = master.authKey,
                passwordUnlockKey = WhspAccountCrypto.encodeKeyBase64Url(master.passwordUnlockKey),
                recoveryKey = recoveryKey,
                recoveryAuthKey = recKeys.recoveryAuthKey,
                recoveryUnlockKey = WhspAccountCrypto.encodeKeyBase64Url(recKeys.recoveryUnlockKey),
                vaultDataKey = WhspAccountCrypto.encodeKeyBase64Url(vaultDataKey),
                passwordWrappedKey = pwWrapped,
                recoveryWrappedKey = recWrapped,
                vault = vault,
                encryptedVault = encryptedVault,
            ),
            pairingVector = PairingVector(
                userCode = "WHSP-2026",
                keypair = pairKp,
                bundle = bundle,
                sealedBundle = sealedBundle,
            ),
        )

        val rootDir = generateSequence(File(".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").exists() }
            ?: error("Could not find project root")
        val vectorFile = File(rootDir, "protocol/test-vectors.json")
        vectorFile.parentFile.mkdirs()
        vectorFile.writeText(prettyJson.encodeToString(vectors) + "\n")
    }
}
