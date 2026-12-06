package dev.whsp.push

import dev.whsp.core.NotificationPayload
import dev.whsp.core.PushCrypto
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class KeptTest {
    @Test
    fun `push keys read back from their keychain bytes`() = runTest {
        val keys = PushCrypto.generateKeys()
        val read = decodePushKeys(encodePushKeys(keys))
        assertContentEquals(keys.publicKey, read.publicKey)
        assertContentEquals(keys.privateKey, read.privateKey)
        assertContentEquals(keys.authSecret, read.authSecret)
        assertEquals(keys.registered, read.registered)
    }

    @Test
    fun `bytes that are not push keys are refused`() {
        listOf(
            "",
            "not json",
            "{}",
            """{"p256dh":"AAAA","auth":"AAAA","private_key":"AAAA"}""",
            """{"p256dh":"!","auth":"!","private_key":"!"}""",
        ).forEach { kept ->
            assertFailsWith<IllegalArgumentException>(kept) { decodePushKeys(kept.encodeToByteArray()) }
        }
    }

    @Test
    fun `a notification is titled by the message or else by its topic`() {
        val plain = noticeText(NotificationPayload(body = "Nightly backup finished"), "backups")
        assertEquals("backups", plain.title)
        assertNull(plain.subtitle)
        assertEquals("Nightly backup finished", plain.body)
        val titled = noticeText(NotificationPayload(title = "Disk alert", body = "94%"), "backups")
        assertEquals("Disk alert", titled.title)
        assertEquals("backups", titled.subtitle)
    }

    @Test
    fun `each priority interrupts as the server's pushes say`() {
        assertEquals(
            listOf(
                Interruption.Passive,
                Interruption.Passive,
                Interruption.Active,
                Interruption.Active,
                Interruption.TimeSensitive,
                Interruption.TimeSensitive,
                Interruption.TimeSensitive,
            ),
            (0..6).map(Interruption::of),
        )
    }
}
