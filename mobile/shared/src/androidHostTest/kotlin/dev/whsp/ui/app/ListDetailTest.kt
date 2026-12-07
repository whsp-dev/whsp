package dev.whsp.ui.app

import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import dev.whsp.ui.components.platform.VerticalFold
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ListDetailTest {
    @Test
    fun `a window narrower than an upright tablet shows one screen at a time`() {
        assertNull(panes(360.dp, null))
        assertNull(panes(799.dp, null))
    }

    @Test
    fun `the list narrows on a narrower window so the message keeps the room`() {
        assertEquals(Panes(340.dp, 1.dp), panes(800.dp, null))
        assertEquals(Panes(400.dp, 1.dp), panes(1280.dp, null))
    }

    @Test
    fun `the split sits on a fold and a hinge's width becomes the gap`() {
        assertEquals(Panes(420.dp, 1.dp), panes(841.dp, VerticalFold(420.dp, 420.dp)))
        assertEquals(Panes(410.dp, 20.dp), panes(840.dp, VerticalFold(410.dp, 430.dp)))
    }

    @Test
    fun `a fold that would leave a side too narrow is left alone`() {
        assertEquals(Panes(340.dp, 1.dp), panes(900.dp, VerticalFold(200.dp, 200.dp)))
    }

    private val wide = ListDetailStrategy<AppKey>(Panes(400.dp, 1.dp))
    private val narrow = ListDetailStrategy<AppKey>(null)

    private fun entry(key: AppKey, metadata: Map<String, Any> = emptyMap()) = NavEntry(key, key.toString(), metadata) {}

    private val home = entry(AppKey.Home, listPane {})
    private val message = entry(AppKey.Message("m1"), detailPane)
    private val settings = entry(AppKey.Settings)

    private fun SceneStrategy<AppKey>.scene(vararg entries: NavEntry<AppKey>) = with(this) { SceneStrategyScope<AppKey>().calculateScene(entries.toList()) }

    @Test
    fun `on a wide window the inbox alone has the panes and back leaves the app`() {
        val scene = assertNotNull(wide.scene(home))
        assertEquals(listOf(home), scene.entries)
        assertEquals(emptyList(), scene.previousEntries)
    }

    @Test
    fun `a message opens beside the inbox and back goes to the inbox`() {
        val scene = assertNotNull(wide.scene(home, message))
        assertEquals(listOf(home, message), scene.entries)
        assertEquals(listOf(home), scene.previousEntries)
        assertEquals(wide.scene(home)?.key, scene.key)
    }

    @Test
    fun `a topic opens beside topics and back goes to topics then the inbox`() {
        val topics = entry(AppKey.Topics(), listPane {})
        val topic = entry(AppKey.Topic("t1"), detailPane)
        val scene = assertNotNull(wide.scene(home, topics, topic))
        assertEquals(listOf(topics, topic), scene.entries)
        assertEquals(listOf(home, topics), scene.previousEntries)
        assertEquals(listOf(home), assertNotNull(wide.scene(home, topics)).previousEntries)
    }

    @Test
    fun `screens that aren't a list and its detail are left to one pane`() {
        assertNull(wide.scene(home, settings))
        assertNull(wide.scene(settings, message))
        assertNull(narrow.scene(home, message))
    }
}
