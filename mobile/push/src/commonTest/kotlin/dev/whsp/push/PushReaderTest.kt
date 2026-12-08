package dev.whsp.push

import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.client.Unreachable
import dev.whsp.client.UpdateRequired
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.NotificationPayload
import dev.whsp.core.PushCrypto
import dev.whsp.core.PushKeyPair
import dev.whsp.core.RelayMessage
import dev.whsp.core.TopicKeyPair
import dev.whsp.core.TopicVault
import dev.whsp.core.VaultTopic
import dev.whsp.core.WebPushPayload
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspCrypto
import dev.whyoleg.cryptography.BinarySize.Companion.bytes
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.DelicateCryptographyApi
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.EC
import dev.whyoleg.cryptography.algorithms.ECDH
import dev.whyoleg.cryptography.algorithms.HKDF
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.random.CryptographyRandom
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val NOW = 1_800_000_000_000
private const val TOKEN = "whsp_tok_test"
private const val BODY_BYTES = 2048

private val base64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
private val json = Json { encodeDefaults = true }

/**
 * What the server does with a push (its `WebPushCrypto`, which this module can't see): [plaintext] sealed for [keys] as one padded
 * `aes128gcm` record (RFC 8291), in Base64URL as a push's `whsp` field carries it. The test's own.
 */
@OptIn(DelicateCryptographyApi::class)
private suspend fun sealPush(plaintext: String, keys: PushKeyPair): String {
    val provider = CryptographyProvider.Default
    val ecdh = provider.get(ECDH)
    val hkdf = provider.get(HKDF)
    val sender = ecdh.keyPairGenerator(EC.Curve.P256).generateKey()
    val senderPublic = sender.publicKey.encodeToByteArray(EC.PublicKey.Format.RAW)
    val receiver = ecdh.publicKeyDecoder(EC.Curve.P256).decodeFromByteArray(EC.PublicKey.Format.RAW, keys.publicKey)
    val secret = sender.privateKey.sharedSecretGenerator().generateSharedSecretToByteArray(receiver)
    val salt = CryptographyRandom.nextBytes(16)
    suspend fun derive(ikm: ByteArray, salt: ByteArray, info: ByteArray, size: Int) =
        hkdf.secretDerivation(SHA256, size.bytes, salt, info).deriveSecretToByteArray(ikm)
    val ikm = derive(secret, keys.authSecret, "WebPush: info".encodeToByteArray() + byteArrayOf(0) + keys.publicKey + senderPublic, 32)
    val cek = derive(ikm, salt, "Content-Encoding: aes128gcm".encodeToByteArray() + byteArrayOf(0), 16)
    val nonce = derive(ikm, salt, "Content-Encoding: nonce".encodeToByteArray() + byteArrayOf(0), 12)
    val text = plaintext.encodeToByteArray()
    val record = text + byteArrayOf(2) + ByteArray(BODY_BYTES - 86 - 17 - text.size)
    val sealed = provider.get(AES.GCM).keyDecoder().decodeFromByteArray(AES.Key.Format.RAW, cek).cipher().encryptWithIv(nonce, record)
    return base64Url.encode(salt + byteArrayOf(0, 0, 0x10, 0, senderPublic.size.toByte()) + senderPublic + sealed)
}

/** The server as a push's fetches see it: the newest message of each topic and the vault, or [failure] thrown. */
private class FakeFetch : PushFetch {
    val newest = mutableMapOf<String, RelayMessage>()
    var vault: EncryptedVaultRecord? = null
    var failure: Exception? = null
    val asked = mutableListOf<String>()

    override suspend fun newest(token: String, topicId: String): RelayMessage? {
        asked += "newest $token $topicId"
        failure?.let { throw it }
        return newest[topicId]
    }

    override suspend fun vault(token: String): EncryptedVaultRecord? {
        asked += "vault $token"
        failure?.let { throw it }
        return vault
    }
}

/** A phone with an account open: its push keys and session as the keychain items hold them, and a vault of the topics given. */
private class Phone(val keys: PushKeyPair, val vaultKey: ByteArray) {
    val fetch = FakeFetch()
    var session: ByteArray? = null
    var pushKeys: ByteArray? = encodePushKeys(keys)
    var now = NOW
    var mark: String? = null
    val reader = PushReader({ session }, { pushKeys }, fetch, { now }, "1.2.0") { mark }

    suspend fun vault(vararg topics: VaultTopic): EncryptedVaultRecord =
        EncryptedVaultRecord(1, WhspAccountCrypto.encryptVault(vaultKey, TopicVault(updatedAtMs = NOW, topics = topics.toList())), "wrapped", "wrapped", NOW)

    /** The session item as mobile/shared's `SessionRecord` writes it, account and email included. */
    suspend fun signIn(vararg topics: VaultTopic) {
        val record = json.encodeToString(EncryptedVaultRecord.serializer(), vault(*topics))
        val key = WhspAccountCrypto.encodeKeyBase64Url(vaultKey)
        session = """{"account_id":"acct","email":"alice@example.com","token":"$TOKEN","vault_data_key":"$key","vault":$record}""".encodeToByteArray()
    }

    suspend fun push(payload: WebPushPayload): PushNotice? = reader.read(sealPush(json.encodeToString(WebPushPayload.serializer(), payload), keys))
}

private suspend fun phone() = Phone(PushCrypto.generateKeys(), WhspAccountCrypto.generateVaultDataKey())

private fun TopicKeyPair.inVault(name: String, muted: Boolean = false) =
    VaultTopic(topicId, name, publicKey = publicKey, privateKey = privateKey, createdAtMs = NOW, muted = muted)

private suspend fun TopicKeyPair.message(id: String, body: String, title: String? = null, priority: Int = 3, expiresAtMs: Long? = null) = RelayMessage(
    id,
    topicId,
    ciphertext = WhspCrypto.seal(publicKey, NotificationPayload(title, body, priority)),
    createdAtMs = NOW,
    priority = priority,
    expiresAtMs = expiresAtMs,
)

class PushReaderTest {
    @Test
    fun `a push carrying its message is read as the topic's name and the message's text`() = runTest {
        val phone = phone()
        val topic = WhspCrypto.generateTopicKeyPair()
        phone.signIn(topic.inVault("backups"))
        val notice = assertNotNull(phone.push(WebPushPayload(1, topic.topicId, topic.message("m1", "Nightly backup finished", expiresAtMs = NOW + 1))))
        assertEquals("backups", notice.title)
        assertNull(notice.subtitle)
        assertEquals("Nightly backup finished", notice.body)
        assertEquals("m1", notice.messageId)
        assertEquals(topic.topicId, notice.topicId)
        assertEquals(1, notice.count)
        assertEquals(NOW + 1, notice.expiresAtMs)
        assertFalse(notice.unwanted)
        // Nothing was asked of the server.
        assertEquals(emptyList(), phone.fetch.asked)
    }

    @Test
    fun `a message with a title of its own shows it with the topic's name under it`() = runTest {
        val phone = phone()
        val topic = WhspCrypto.generateTopicKeyPair()
        phone.signIn(topic.inVault("backups"))
        val notice = assertNotNull(phone.push(WebPushPayload(3, topic.topicId, topic.message("m1", "Root filesystem at 94%", title = "Disk alert"))))
        assertEquals("Disk alert", notice.title)
        assertEquals("backups", notice.subtitle)
        assertEquals("Root filesystem at 94%", notice.body)
        assertEquals(3, notice.count)
    }

    @Test
    fun `a push without its message fetches the newest of its topic`() = runTest {
        val phone = phone()
        val topic = WhspCrypto.generateTopicKeyPair()
        phone.signIn(topic.inVault("backups"))
        phone.fetch.newest[topic.topicId] = topic.message("m9", "A long message")
        val notice = assertNotNull(phone.push(WebPushPayload(2, topic.topicId)))
        assertEquals("A long message", notice.body)
        assertEquals("m9", notice.messageId)
        assertEquals(2, notice.count)
        assertEquals(listOf("newest $TOKEN ${topic.topicId}"), phone.fetch.asked)
    }

    @Test
    fun `a push without its message keeps the placeholder when the fetch fails or finds nothing`() = runTest {
        val phone = phone()
        val topic = WhspCrypto.generateTopicKeyPair()
        phone.signIn(topic.inVault("backups"))
        assertNull(phone.push(WebPushPayload(1, topic.topicId)))
        phone.fetch.failure = Unreachable("https://example.com", "offline")
        assertNull(phone.push(WebPushPayload(1, topic.topicId)))
        phone.fetch.failure = ServerRefusal(401, "invalid_token", "signed out")
        assertNull(phone.push(WebPushPayload(1, topic.topicId)))
    }

    @Test
    fun `a fetch refused as too old for the server says to update`() = runTest {
        val phone = phone()
        val topic = WhspCrypto.generateTopicKeyPair()
        phone.signIn(topic.inVault("backups"))
        phone.fetch.failure = UpdateRequired("too old", "ios", "1.3.0")
        assertEquals("1.3.0", assertFailsWith<PushNeedsUpdate> { phone.push(WebPushPayload(1, topic.topicId)) }.minVersion)
        phone.fetch.failure = ServerRefusal(426, ErrorCode.UPDATE_REQUIRED, "too old")
        assertNull(assertFailsWith<PushNeedsUpdate> { phone.push(WebPushPayload(1, topic.topicId)) }.minVersion)
    }

    @Test
    fun `a push to an app under the update mark says to update without the server`() = runTest {
        val phone = phone()
        val topic = WhspCrypto.generateTopicKeyPair()
        phone.signIn(topic.inVault("backups"))
        phone.mark = "1.3.0"
        val push = WebPushPayload(1, topic.topicId, topic.message("m1", "hi"))
        assertEquals("1.3.0", assertFailsWith<PushNeedsUpdate> { phone.push(push) }.minVersion)
        assertTrue(phone.fetch.asked.isEmpty())
    }

    @Test
    fun `a push to an app the update mark is met by reads as ever`() = runTest {
        val phone = phone()
        val topic = WhspCrypto.generateTopicKeyPair()
        phone.signIn(topic.inVault("backups"))
        phone.mark = "1.2.0"
        assertNotNull(phone.push(WebPushPayload(1, topic.topicId, topic.message("m1", "hi"))))
        phone.mark = "not a version"
        assertNotNull(phone.push(WebPushPayload(1, topic.topicId, topic.message("m2", "hi"))))
    }

    @Test
    fun `a blob that is not a push for this phone keeps the placeholder`() = runTest {
        val phone = phone()
        val topic = WhspCrypto.generateTopicKeyPair()
        phone.signIn(topic.inVault("backups"))
        val payload = json.encodeToString(WebPushPayload.serializer(), WebPushPayload(1, topic.topicId, topic.message("m1", "hi")))
        assertNull(phone.reader.read(""))
        assertNull(phone.reader.read("not base64 !!"))
        assertNull(phone.reader.read("AAAA"))
        assertNull(phone.reader.read(sealPush(payload, PushCrypto.generateKeys())))
        assertNull(phone.reader.read(sealPush("not json", phone.keys)))
        assertNull(phone.reader.read(sealPush(payload, phone.keys).dropLast(8)))
        assertNotNull(phone.reader.read(sealPush(payload, phone.keys)))
    }

    @Test
    fun `a phone with no account open or no push keys keeps the placeholder`() = runTest {
        val phone = phone()
        val topic = WhspCrypto.generateTopicKeyPair()
        val push = WebPushPayload(1, topic.topicId, topic.message("m1", "hi"))
        // Locked or signed out: the session item is gone.
        assertNull(phone.push(push))
        phone.session = "not a session".encodeToByteArray()
        assertNull(phone.push(push))
        phone.signIn(topic.inVault("backups"))
        phone.pushKeys = null
        assertNull(phone.push(push))
        phone.pushKeys = "not keys".encodeToByteArray()
        assertNull(phone.push(push))
    }

    @Test
    fun `a topic made on another device is found in the server's vault`() = runTest {
        val phone = phone()
        val old = WhspCrypto.generateTopicKeyPair()
        val new = WhspCrypto.generateTopicKeyPair()
        phone.signIn(old.inVault("backups"))
        val push = WebPushPayload(1, new.topicId, new.message("m1", "First message"))
        // The server has no newer vault, or can't be reached: the placeholder.
        assertNull(phone.push(push))
        phone.fetch.vault = phone.vault(old.inVault("backups"))
        assertNull(phone.push(push))
        phone.fetch.failure = Unreachable("https://example.com", "offline")
        assertNull(phone.push(push))
        phone.fetch.failure = null
        phone.fetch.vault = phone.vault(old.inVault("backups"), new.inVault("deploys"))
        val notice = assertNotNull(phone.push(push))
        assertEquals("deploys", notice.title)
        assertEquals("First message", notice.body)
        assertTrue(phone.fetch.asked.all { it == "vault $TOKEN" })
    }

    @Test
    fun `a message of another topic than the push names is never shown as its own`() = runTest {
        val phone = phone()
        val named = WhspCrypto.generateTopicKeyPair()
        val other = WhspCrypto.generateTopicKeyPair()
        phone.signIn(named.inVault("backups"), other.inVault("deploys"))
        assertNull(phone.push(WebPushPayload(1, named.topicId, other.message("m1", "hi"))))
        // The named topic's own newest is what shows.
        phone.fetch.newest[named.topicId] = named.message("m2", "The real one")
        assertEquals("The real one", phone.push(WebPushPayload(1, named.topicId, other.message("m1", "hi")))?.body)
    }

    @Test
    fun `a message that does not open with its topic's key keeps the placeholder`() = runTest {
        val phone = phone()
        val topic = WhspCrypto.generateTopicKeyPair()
        val stranger = WhspCrypto.generateTopicKeyPair()
        phone.signIn(topic.inVault("backups"))
        val forged = stranger.message("m1", "hi").copy(topicId = topic.topicId)
        assertNull(phone.push(WebPushPayload(1, topic.topicId, forged)))
        assertNull(phone.push(WebPushPayload(1, topic.topicId, forged.copy(ciphertext = "AAAA"))))
    }

    @Test
    fun `a message that expired before it arrived is marked and says nothing of itself`() = runTest {
        val phone = phone()
        val topic = WhspCrypto.generateTopicKeyPair()
        phone.signIn(topic.inVault("backups"))
        val push = WebPushPayload(1, topic.topicId, topic.message("m1", "Secret for an hour", title = "Code", expiresAtMs = NOW + 1000))
        assertFalse(assertNotNull(phone.push(push)).expired)
        phone.now = NOW + 1000
        val notice = assertNotNull(phone.push(push))
        assertTrue(notice.expired)
        assertTrue(notice.unwanted)
        assertEquals("backups", notice.title)
        assertNull(notice.subtitle)
        assertNull(notice.body)
        assertEquals("m1", notice.messageId)
    }

    @Test
    fun `a message of a topic muted since is marked and keeps its text`() = runTest {
        val phone = phone()
        val topic = WhspCrypto.generateTopicKeyPair()
        phone.signIn(topic.inVault("backups", muted = true))
        val notice = assertNotNull(phone.push(WebPushPayload(1, topic.topicId, topic.message("m1", "hi"))))
        assertTrue(notice.muted)
        assertTrue(notice.unwanted)
        assertFalse(notice.expired)
        assertEquals("hi", notice.body)
    }

    @Test
    fun `a count below one is read as one`() = runTest {
        val phone = phone()
        val topic = WhspCrypto.generateTopicKeyPair()
        phone.signIn(topic.inVault("backups"))
        assertEquals(1, phone.push(WebPushPayload(0, topic.topicId, topic.message("m1", "hi")))?.count)
    }
}
