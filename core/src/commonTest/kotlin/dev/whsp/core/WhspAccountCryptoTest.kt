package dev.whsp.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class WhspAccountCryptoTest {
    @Test
    fun `master keys are deterministic and ignore email case and spaces`() = runTest {
        val a = WhspAccountCrypto.deriveMasterKeys("  Alice@Example.COM ", "correct-horse-battery-staple", iterations = 2_000)
        val b = WhspAccountCrypto.deriveMasterKeys("alice@example.com", "correct-horse-battery-staple", iterations = 2_000)
        assertEquals(a.authKey, b.authKey)
        assertContentEquals(a.passwordUnlockKey, b.passwordUnlockKey)

        val wrongPw = WhspAccountCrypto.deriveMasterKeys("alice@example.com", "wrong-password", iterations = 2_000)
        assertNotEquals(a.authKey, wrongPw.authKey)
    }

    @Test
    fun `the vault opens with either the password or the recovery key`() = runTest {
        val keys = WhspAccountCrypto.deriveMasterKeys("alice@whsp.dev", "hunter2-strong-pass", iterations = 1_000)
        val recoveryKey = WhspAccountCrypto.generateRecoveryKey()
        assertTrue(recoveryKey.startsWith(WhspProtocol.REC_PREFIX))
        val recKeys = WhspAccountCrypto.deriveRecoveryKeys(recoveryKey)

        val dataKey = WhspAccountCrypto.generateVaultDataKey()
        val pwWrapped = WhspAccountCrypto.wrapVaultDataKey(keys.passwordUnlockKey, dataKey, "password")
        val recWrapped = WhspAccountCrypto.wrapVaultDataKey(recKeys.recoveryUnlockKey, dataKey, "recovery")

        assertContentEquals(dataKey, WhspAccountCrypto.unwrapVaultDataKey(keys.passwordUnlockKey, pwWrapped, "password"))
        assertContentEquals(dataKey, WhspAccountCrypto.unwrapVaultDataKey(recKeys.recoveryUnlockKey, recWrapped, "recovery"))

        // Swapping wrap purpose AAD must fail authentication.
        assertFails {
            WhspAccountCrypto.unwrapVaultDataKey(keys.passwordUnlockKey, pwWrapped, "recovery")
        }

        val topicKp = WhspCrypto.generateTopicKeyPair()
        val vault = TopicVault(
            updatedAtMs = 1_796_472_000_000L,
            topics = listOf(
                VaultTopic(
                    topicId = topicKp.topicId,
                    name = "prod-alerts",
                    icon = "server",
                    publicKey = topicKp.publicKey,
                    privateKey = topicKp.privateKey,
                    createdAtMs = 1_796_472_000_000L,
                ),
            ),
        )
        val encryptedVault = WhspAccountCrypto.encryptVault(dataKey, vault)
        assertTrue(!encryptedVault.contains("prod-alerts"))
        assertEquals(vault, WhspAccountCrypto.decryptVault(dataKey, encryptedVault))

        assertFails {
            WhspAccountCrypto.decryptVault(ByteArray(32) { 0x42 }, encryptedVault)
        }
    }

    @Test
    fun `the full 600000 iteration kdf runs on every target`() = runTest {
        val full = WhspAccountCrypto.deriveMasterKeys("ops@whsp.dev", "zero-knowledge-test")
        assertEquals(43, full.authKey.length)
        assertEquals(32, full.passwordUnlockKey.size)
    }

    @Test
    fun `a pairing bundle opens only with its cli key and user code`() = runTest {
        val pair = WhspAccountCrypto.generatePairingKeyPair()
        assertTrue(pair.publicKey.startsWith(WhspProtocol.PAIR_PUB_PREFIX))
        assertTrue(pair.privateKey.startsWith(WhspProtocol.PAIR_SEC_PREFIX))

        val bundle = DeviceBundlePayload(
            accountId = "acct_12345",
            email = "ops@whsp.dev",
            token = "whsp_tok_secret_cli_token",
            vaultDataKey = WhspAccountCrypto.encodeKeyBase64Url(WhspAccountCrypto.generateVaultDataKey()),
        )

        val sealed = WhspAccountCrypto.sealDeviceBundle(pair.publicKey, "abcd-1234", bundle)
        val opened = WhspAccountCrypto.openDeviceBundle(pair.privateKey, "ABCD1234", sealed)
        assertEquals(bundle, opened)

        // Mismatched pairing user code must fail AAD check.
        assertFails {
            WhspAccountCrypto.openDeviceBundle(pair.privateKey, "WXYZ-9999", sealed)
        }

        // Wrong pairing private key must fail.
        val otherPair = WhspAccountCrypto.generatePairingKeyPair()
        assertFails {
            WhspAccountCrypto.openDeviceBundle(otherPair.privateKey, "ABCD-1234", sealed)
        }
    }

    @Test
    fun `a vault read and written as json keeps the fields this version does not know`() = runTest {
        val dataKey = WhspAccountCrypto.generateVaultDataKey()
        val newer = """{"version":1,"updated_at_ms":5,"theme":"paper","topics":[{"topic_id":"t1","name":"alerts","public_key":"p",""" +
            """"private_key":"s","created_at_ms":1,"color":"#ff0000"}]}"""
        val sealed = WhspAccountCrypto.encryptVaultJson(dataKey, Json.parseToJsonElement(newer).jsonObject)

        val opened = WhspAccountCrypto.decryptVaultJson(dataKey, sealed)
        assertEquals(Json.parseToJsonElement(newer), opened)
        assertEquals("alerts", WhspAccountCrypto.decryptVault(dataKey, sealed).topics.single().name, "the typed view reads it too")
        assertFails { WhspAccountCrypto.decryptVaultJson(ByteArray(32) { 0x42 }, sealed) }
    }

    @Test
    fun `a vault newer than this version opens but is never encrypted again`() = runTest {
        val dataKey = WhspAccountCrypto.generateVaultDataKey()
        val newer = WhspProtocol.VAULT_VERSION + 1
        val text = """{"version":$newer,"updated_at_ms":5,"folders":[],"topics":[{"topic_id":"t1","name":"alerts","public_key":"p",""" +
            """"private_key":"s","created_at_ms":1}]}"""
        val sealed = WhspAccountCrypto.sealVault(dataKey, text)

        val opened = WhspAccountCrypto.decryptVaultJson(dataKey, sealed)
        val vault = WhspAccountCrypto.decryptVault(dataKey, sealed)
        assertEquals("alerts", vault.topics.single().name)
        assertFalse(vault.isEditable)
        assertEquals(newer, WhspAccountCrypto.vaultVersion(opened))
        assertEquals(newer, assertFailsWith<NewerVaultException> { WhspAccountCrypto.encryptVaultJson(dataKey, opened) }.version)
        assertFailsWith<NewerVaultException> { WhspAccountCrypto.encryptVault(dataKey, vault) }
    }

    @Test
    fun `a vault without a version is this version and one with a version that is not a number is never written`() = runTest {
        val dataKey = WhspAccountCrypto.generateVaultDataKey()
        val unversioned = Json.parseToJsonElement("""{"updated_at_ms":5,"topics":[]}""").jsonObject
        assertEquals(WhspProtocol.VAULT_VERSION, WhspAccountCrypto.vaultVersion(unversioned))
        WhspAccountCrypto.encryptVaultJson(dataKey, unversioned)
        assertTrue(TopicVault(updatedAtMs = 5).isEditable)

        val odd = Json.parseToJsonElement("""{"version":"1","updated_at_ms":5,"topics":[]}""").jsonObject
        assertFailsWith<NewerVaultException> { WhspAccountCrypto.encryptVaultJson(dataKey, odd) }
    }

    @Test
    fun `a device name opens only with its key and for its own device`() = runTest {
        val dataKey = WhspAccountCrypto.generateVaultDataKey()
        val sealed = WhspAccountCrypto.sealDeviceName(dataKey, "device-0001", "Pixel 9")
        assertEquals("Pixel 9", WhspAccountCrypto.openDeviceName(dataKey, "device-0001", sealed))
        assertFailsWith<Throwable> { WhspAccountCrypto.openDeviceName(dataKey, "device-0002", sealed) }
        assertFailsWith<Throwable> { WhspAccountCrypto.openDeviceName(WhspAccountCrypto.generateVaultDataKey(), "device-0001", sealed) }
    }

    @Test
    fun `a device name is one to a hundred characters`() = runTest {
        val dataKey = WhspAccountCrypto.generateVaultDataKey()
        assertFailsWith<IllegalArgumentException> { WhspAccountCrypto.sealDeviceName(dataKey, "device-0001", "") }
        assertFailsWith<IllegalArgumentException> { WhspAccountCrypto.sealDeviceName(dataKey, "device-0001", "x".repeat(101)) }
        val longest = WhspAccountCrypto.sealDeviceName(dataKey, "device-0001", "工".repeat(WhspProtocol.MAX_DEVICE_NAME_LENGTH))
        assertEquals(438, longest.length, "the longest sealed name the server takes")
    }
}
