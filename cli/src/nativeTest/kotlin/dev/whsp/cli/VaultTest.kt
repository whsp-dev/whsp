package dev.whsp.cli

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

/** The changes the CLI makes to a vault's JSON and the words for refusals, without a server. */
class VaultTest {
    private fun vault(): JsonObject = Json.parseToJsonElement(
        """{"version":1,"updated_at_ms":1,"theme":"paper","topics":[""" +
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
    fun `refusals the cli knows get its own words chosen by the code`() {
        assertEquals(
            "this account has 100 topics, the most it can hold: remove one ('whsp topics rm <name>') to add another",
            refusalMessage(ServerRefusal(403, "topic_limit", "anything the server says")),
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
        assertEquals("the server is busy: try again in a moment (server_busy)", refusalMessage(ServerRefusal(503, "server_busy", "x")))
        assertEquals("Something new (new_code)", refusalMessage(ServerRefusal(400, "new_code", "Something new")))
        assertEquals("the server answered HTTP 502 (HTTP 502)", refusalMessage(ServerRefusal(502, null, "the server answered HTTP 502")))
    }
}
