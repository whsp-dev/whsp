package dev.whsp.cli

import dev.whsp.client.ServerRefusal
import dev.whsp.client.VaultChange
import dev.whsp.client.VaultSnapshot
import dev.whsp.core.WhspProtocol
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The changes the CLI makes to a vault's JSON, the rule for a newer vault, and the words for refusals, without a server. */
class VaultTest {
    private fun vault(version: Int = WhspProtocol.VAULT_VERSION): JsonObject = Json.parseToJsonElement(
        """{"version":$version,"updated_at_ms":1,"theme":"paper","topics":[""" +
            """{"topic_id":"t1","name":"alerts","public_key":"p1","private_key":"s1","created_at_ms":1,"color":"#ff0000"},""" +
            """{"topic_id":"t2","name":"backups","public_key":"p2","private_key":"s2","created_at_ms":1,"muted":true}]}""",
    ).jsonObject

    private fun topic(vault: JsonObject, index: Int) = vault.getValue("topics").jsonArray[index].jsonObject

    @Test
    fun `muting changes only that topic and keeps the fields the cli does not know`() {
        val muted = VaultChange.SetMuted("t1", muted = true).applyTo(vault(), nowMs = 9)
        assertEquals("true", topic(muted, 0).getValue("muted").jsonPrimitive.content)
        assertEquals("#ff0000", topic(muted, 0).getValue("color").jsonPrimitive.content)
        assertEquals("paper", muted.getValue("theme").jsonPrimitive.content)
        assertEquals(topic(vault(), 1), topic(muted, 1))
        assertEquals("9", muted.getValue("updated_at_ms").jsonPrimitive.content)

        val unmuted = VaultChange.SetMuted("t2", muted = false).applyTo(vault(), nowMs = 9)
        assertEquals("false", topic(unmuted, 1).getValue("muted").jsonPrimitive.content)
        assertEquals(listOf(false, false), VaultSnapshot(1, unmuted).topics.map { it.muted })
    }

    @Test
    fun `a vault a newer whsp wrote is read but refuses every edit`() {
        val current = VaultSnapshot(1, vault())
        assertSame(current, current.requireEditable())

        val newer = VaultSnapshot(1, vault(WhspProtocol.VAULT_VERSION + 1))
        assertEquals(listOf("alerts", "backups"), newer.topics.map { it.name })
        assertEquals("p1", newer.require("alerts").publicKey)
        val refused = assertFailsWith<CommandFailure> { newer.requireEditable() }
        assertTrue(refused.message.orEmpty().contains("newer whsp (vault version 2; this one knows 1)"), refused.message)
        assertTrue(refused.message.orEmpty().endsWith("update whsp to change your topics"), refused.message)
    }

    @Test
    fun `refusals the cli knows get its own words chosen by the code`() {
        assertEquals(
            "this account has 5 topics, the most this server lets it hold: remove one ('whsp topics rm <name>') to add another (topic_limit)",
            refusalMessage(ServerRefusal(403, "topic_limit", "anything the server says", limit = 5)),
        )
        assertEquals(
            "this account has as many topics as this server lets it hold: remove one ('whsp topics rm <name>') to add another (topic_limit)",
            refusalMessage(ServerRefusal(403, "topic_limit", "an older server names no limit")),
        )
        assertEquals(
            "this account's topics have sent their 250 messages for today: sending works again in 3 h 12 min, when the next day starts (UTC) (daily_limit)",
            refusalMessage(ServerRefusal(403, "daily_limit", "x", retryAfterSeconds = 3 * 3_600 + 12 * 60, limit = 250)),
        )
        assertEquals(
            "this account's topics have sent their 1 message for today: sending works again when the next day starts (UTC) (daily_limit)",
            refusalMessage(ServerRefusal(403, "daily_limit", "x", limit = 1)),
        )
        assertEquals(
            "too many requests from this address: try again in 42 s (rate_limited)",
            refusalMessage(ServerRefusal(429, "rate_limited", "x", retryAfterSeconds = 42)),
        )
        assertEquals(
            "too many requests from this address: try again in 10 min (rate_limited)",
            refusalMessage(ServerRefusal(429, "rate_limited", "x", retryAfterSeconds = 600)),
        )
        assertEquals("too many requests from this address: try again in a minute (rate_limited)", refusalMessage(ServerRefusal(429, "rate_limited", "x")))
        assertEquals(listOf("1 s", "89 s", "2 min", "89 min", "2 h", "3 h 12 min"), listOf(0L, 89, 90, 89 * 60, 7_200, 11_520).map(::waitFor))
        assertEquals("the server is busy: try again in a moment (server_busy)", refusalMessage(ServerRefusal(503, "server_busy", "x")))
        assertEquals("Something new (new_code)", refusalMessage(ServerRefusal(400, "new_code", "Something new")))
        assertEquals("the server answered HTTP 502 (HTTP 502)", refusalMessage(ServerRefusal(502, null, "the server answered HTTP 502")))
    }
}
