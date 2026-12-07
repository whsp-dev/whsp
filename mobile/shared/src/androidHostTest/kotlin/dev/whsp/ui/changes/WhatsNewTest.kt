package dev.whsp.ui.changes

import dev.whsp.data.MemoryPreferences
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.changes_title
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WhatsNewTest {
    private val both = setOf(ChangePlatform.Android, ChangePlatform.Ios)

    private fun change(id: String, notable: Boolean = true, kind: ChangeKind = ChangeKind.New, platforms: Set<ChangePlatform> = both) =
        Change(id, kind, Res.string.changes_title, notable, platforms)

    private val releases =
        listOf(
            Release("1.10.0", "2026-12-20", listOf(change("a"), change("b", notable = false, kind = ChangeKind.Fixed))),
            Release("1.2.0", "2026-12-12", listOf(change("c"), change("d"), change("e"), change("ios", platforms = setOf(ChangePlatform.Ios)))),
            Release("1.1.0", "2026-12-06", listOf(change("f", kind = ChangeKind.Better))),
        )

    @Test
    fun `a phone new to whsp keeps the newest release and pops nothing up`() {
        val preferences = MemoryPreferences()
        val whatsNew = WhatsNew(preferences, releases, ChangePlatform.Android)
        assertEquals("1.10.0", preferences.changesSeen)
        assertNull(whatsNew.popup())
        assertTrue(whatsNew.unseen().isEmpty())
    }

    @Test
    fun `a phone that signed in before the change log sees every release once`() {
        val preferences = MemoryPreferences(email = "alice@example.com")
        val whatsNew = WhatsNew(preferences, releases, ChangePlatform.Android)
        assertEquals("", preferences.changesSeen)
        assertEquals(listOf("1.10.0", "1.2.0", "1.1.0"), whatsNew.unseen().map { it.version })
        whatsNew.markSeen()
        assertNull(whatsNew.popup())
        assertEquals("1.10.0", whatsNew.seen.value)
    }

    @Test
    fun `the pop-up shows three notable changes from the unseen releases and counts the rest`() {
        val whatsNew = WhatsNew(MemoryPreferences(changesSeen = "1.1.0"), releases, ChangePlatform.Android)
        val popup = whatsNew.popup()
        assertEquals("1.10.0", popup?.version)
        assertEquals(listOf("a", "c", "d"), popup?.shown?.map { it.id })
        assertEquals(2, popup?.more)
    }

    @Test
    fun `a change for the other platform is left out`() {
        val android = WhatsNew(MemoryPreferences(), releases, ChangePlatform.Android)
        val ios = WhatsNew(MemoryPreferences(), releases, ChangePlatform.Ios)
        assertFalse(android.releases.flatMap { it.changes }.any { it.id == "ios" })
        assertTrue(ios.releases.flatMap { it.changes }.any { it.id == "ios" })
    }

    @Test
    fun `versions compare by number and an empty one comes first`() {
        assertTrue(newer("1.10.0", "1.9.0"))
        assertFalse(newer("1.2.0", "1.10.0"))
        assertFalse(newer("1.2.0", "1.2.0"))
        assertTrue(newer("0.0.1", ""))
        assertFalse(newer("", ""))
    }

    @Test
    fun `no releases yet keeps an empty seen so the first one shows`() {
        val preferences = MemoryPreferences()
        val whatsNew = WhatsNew(preferences, emptyList(), ChangePlatform.Android)
        assertEquals("", preferences.changesSeen)
        assertNull(whatsNew.popup())
    }
}
