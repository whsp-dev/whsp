package dev.whsp.data

import dev.whsp.core.NotificationPayload
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MessageSearchTest {
    @Test
    fun `a query is its words in lower case without accents`() {
        assertEquals(listOf("disk", "full"), searchTerms("  Disk  FULL "))
        assertEquals(listOf("cafe", "#nas"), searchTerms("Café #NAS"))
        assertEquals(emptyList(), searchTerms("   "))
        assertEquals(emptyList(), searchTerms("#"))
    }

    @Test
    fun `every word must be in the title the body or the tags`() {
        val backup = NotificationPayload(title = "Backup", body = "nas-01 finished in 4 min", tags = listOf("nightly"))
        assertTrue(matchesSearch(backup, searchTerms("backup nas")))
        assertTrue(matchesSearch(backup, searchTerms("NIGHT")))
        assertFalse(matchesSearch(backup, searchTerms("backup failed")))
        assertTrue(matchesSearch(backup, emptyList()))
    }

    @Test
    fun `a word starting with a hash must be a whole tag`() {
        val tagged = NotificationPayload(body = "ci passed", tags = listOf("CI", "deploy"))
        assertTrue(matchesSearch(tagged, searchTerms("#ci")))
        assertFalse(matchesSearch(tagged, searchTerms("#dep")))
        assertFalse(matchesSearch(NotificationPayload(body = "about #ci"), searchTerms("#ci")))
    }

    @Test
    fun `accents and case are ignored on both sides`() {
        assertTrue(matchesSearch(NotificationPayload(body = "Résumé printed"), searchTerms("resume")))
        assertTrue(matchesSearch(NotificationPayload(body = "resume printed"), searchTerms("RÉSUMÉ")))
    }

    @Test
    fun `turkish dotted and dotless i match regardless of case`() {
        assertTrue(matchesSearch(NotificationPayload(body = "İstanbul"), searchTerms("istanbul")))
        assertTrue(matchesSearch(NotificationPayload(body = "İSTANBUL"), searchTerms("istanbul")))
        assertTrue(matchesSearch(NotificationPayload(body = "Işık"), searchTerms("ışık")))
        assertTrue(matchesSearch(NotificationPayload(body = "İstanbul"), searchTerms("ISTANBUL")))
    }
}
