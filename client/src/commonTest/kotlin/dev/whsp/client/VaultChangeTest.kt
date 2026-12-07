package dev.whsp.client

import dev.whsp.core.NewerVaultException
import dev.whsp.core.TopicVault
import dev.whsp.core.VaultTopic
import dev.whsp.core.WhspProtocol
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** The name rules the web has, renaming a vault's JSON, and the vault a newer whsp wrote, without a server. */
class VaultChangeTest {
    private val topics = listOf(
        VaultTopic("t1", "Alerts", publicKey = "p1", privateKey = "s1", createdAtMs = 1),
        VaultTopic("t2", "backups", publicKey = "p2", privateKey = "s2", createdAtMs = 1),
    )

    @Test
    fun `a name is trimmed and must not be blank`() {
        assertEquals(TopicNameProblem.BLANK, TopicNames.problem(topics, ""))
        assertEquals(TopicNameProblem.BLANK, TopicNames.problem(topics, "   "))
        assertNull(TopicNames.problem(topics, "  deploys  "))
    }

    @Test
    fun `a name is unique ignoring case except for the topic being renamed`() {
        assertEquals(TopicNameProblem.TAKEN, TopicNames.problem(topics, "alerts"))
        assertEquals(TopicNameProblem.TAKEN, TopicNames.problem(topics, " BACKUPS "))
        assertNull(TopicNames.problem(topics, "alerts", exceptId = "t1"))
        assertEquals(TopicNameProblem.TAKEN, TopicNames.problem(topics, "alerts", exceptId = "t2"))
    }

    @Test
    fun `a name holds at most 64 characters as people see them`() {
        assertNull(TopicNames.problem(topics, "a".repeat(64)))
        assertEquals(TopicNameProblem.TOO_LONG, TopicNames.problem(topics, "a".repeat(65)))
        // Each a family emoji joined from four people, seven code points and eleven UTF-16 units: one character to a person.
        val family = "👨‍👩‍👧‍👦"
        assertNull(TopicNames.problem(topics, family.repeat(64)))
        assertEquals(TopicNameProblem.TOO_LONG, TopicNames.problem(topics, family.repeat(65)))
    }

    @Test
    fun `characters count as people see them`() {
        assertEquals(1, graphemeCount("é"))
        assertEquals(1, graphemeCount("👍🏽"))
        assertEquals(2, graphemeCount("🇩🇪🇯🇵"))
        assertEquals(1, graphemeCount("❤️"))
        assertEquals(1, graphemeCount("\r\n"))
        assertEquals(3, graphemeCount("日本語"))
    }

    @Test
    fun `renaming changes only that topic name trimmed`() {
        val vault = VaultSnapshot(1, TopicVault(updatedAtMs = 1, topics = topics))
        val renamed = VaultSnapshot(2, VaultChange.Rename("t2", "  nightly ").applyTo(vault.json, nowMs = 7))
        assertEquals(listOf("Alerts", "nightly"), renamed.topics.map { it.name })
        assertEquals(topics[1].copy(name = "nightly"), renamed.topics[1])
        assertEquals(7, renamed.vault.updatedAtMs)
    }

    @Test
    fun `a vault a newer whsp wrote is never written`() = runTest {
        val newer = VaultSnapshot(1, TopicVault(version = WhspProtocol.VAULT_VERSION + 1, updatedAtMs = 1, topics = topics))
        var writes = 0
        assertFailsWith<NewerVaultException> {
            editVault(read = { newer }, write = { _, _ -> writes++ }, nowMs = { 1 }) { VaultChange.Remove("t1") }
        }
        assertEquals(0, writes)
    }
}
