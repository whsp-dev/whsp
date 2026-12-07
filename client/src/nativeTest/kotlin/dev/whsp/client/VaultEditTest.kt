package dev.whsp.client

import dev.whsp.core.PutVaultRequest
import dev.whsp.core.VaultTopic
import dev.whsp.core.WhspAccountCrypto
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** [editVault] against a real server: `PUT /v1/account/vault` with `expected_revision`, retried when another device wrote first. */
class VaultEditTest {
    private class Account(val relay: TestRelay, val token: String) {
        private val key = relay.vaultKey(token)

        suspend fun read(): VaultSnapshot {
            val record = relay.account.vault(token)
            return VaultSnapshot(record.revision, WhspAccountCrypto.decryptVaultJson(key, record.encryptedVault))
        }

        suspend fun write(current: VaultSnapshot, changed: JsonObject) {
            val encrypted = WhspAccountCrypto.encryptVaultJson(key, changed)
            relay.account.putVault(token, PutVaultRequest(expectedRevision = current.revision, encryptedVault = encrypted))
        }

        /** Another device's edit: [change] made to the latest vault and saved, outside [editVault]. */
        suspend fun elsewhere(change: VaultChange) {
            val current = read()
            write(current, change.applyTo(current.json, nowMs = 2))
        }
    }

    private fun topic(id: String, name: String) = VaultTopic(id, name, publicKey = "p-$id", privateKey = "s-$id", createdAtMs = 1)

    @Test
    fun `an edit that meets a write from another device reads again and keeps both`() = withRelay { relay ->
        val account = Account(relay, relay.signUp())
        var reads = 0
        val made = editVault(
            read = {
                // The first read is stale by the time it's written: another device adds a topic in between.
                account.read().also { if (++reads == 1) account.elsewhere(VaultChange.Add(topic("t1", "backups"))) }
            },
            write = account::write,
            nowMs = { 5 },
        ) { VaultChange.Add(topic("t2", "alerts")) }

        assertEquals(2, reads)
        assertEquals("t2", (made as VaultChange.Add).topic.topicId)
        assertEquals(listOf("backups", "alerts"), account.read().topics.map { it.name })
    }

    @Test
    fun `an edit asks again on each try and can find nothing left to do`() = withRelay { relay ->
        val account = Account(relay, relay.signUp())
        account.elsewhere(VaultChange.Add(topic("t1", "backups")))
        var asked = 0
        val made = editVault(read = account::read, write = { current, changed ->
            // Another device removes the topic first, so the retry finds it gone.
            if (asked == 1) account.elsewhere(VaultChange.Remove("t1"))
            account.write(current, changed)
        }, nowMs = { 5 }) { current ->
            asked++
            VaultChange.SetMuted("t1", muted = true).takeIf { current.topics.any { it.topicId == "t1" } }
        }
        assertEquals(null, made)
        assertEquals(2, asked)
        assertEquals(emptyList(), account.read().topics)
    }

    @Test
    fun `an edit keeps the fields this client does not know`() = withRelay { relay ->
        val account = Account(relay, relay.signUp())
        val start = account.read()
        val withExtras = JsonObject(
            start.json + mapOf(
                "theme" to JsonPrimitive("paper"),
                "topics" to VaultChange.Add(topic("t1", "backups")).applyTo(start.json, 1).getValue("topics").jsonArray.let { topics ->
                    JsonArray(topics.map { JsonObject(it.jsonObject + ("color" to JsonPrimitive("#ff0000"))) })
                },
            ),
        )
        account.write(start, withExtras)

        editVault(read = account::read, write = account::write, nowMs = { 9 }) { VaultChange.Rename("t1", "  nightly backups ") }

        val after = account.read()
        assertEquals("paper", after.json.getValue("theme").jsonPrimitive.content)
        val saved = after.json.getValue("topics").jsonArray.single().jsonObject
        assertEquals("#ff0000", saved.getValue("color").jsonPrimitive.content)
        assertEquals("nightly backups", saved.getValue("name").jsonPrimitive.content)
        assertEquals("9", after.json.getValue("updated_at_ms").jsonPrimitive.content)
    }

    @Test
    fun `an edit that loses every try gives up without saving`() = withRelay { relay ->
        val account = Account(relay, relay.signUp())
        var tries = 0
        val failure = assertFailsWith<VaultKeptChanging> {
            editVault(read = account::read, write = { current, changed ->
                tries++
                account.elsewhere(VaultChange.Add(topic("t$tries", "other $tries")))
                account.write(current, changed)
            }, nowMs = { 5 }, tries = 3) { VaultChange.Add(topic("mine", "mine")) }
        }
        assertEquals(3, failure.tries)
        assertEquals(3, tries)
        assertEquals(listOf("other 1", "other 2", "other 3"), account.read().topics.map { it.name })
    }
}
