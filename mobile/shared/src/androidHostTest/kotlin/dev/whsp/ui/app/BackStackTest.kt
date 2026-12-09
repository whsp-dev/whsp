package dev.whsp.ui.app

import androidx.navigation3.runtime.NavKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BackStackTest {
    private fun stack(vararg keys: AppKey): MutableList<NavKey> = keys.toMutableList()

    @Test
    fun `on a wide window a notification closes what was over the inbox and opens beside it`() {
        val keys = stack(AppKey.Home, AppKey.Settings, AppKey.Devices)
        keys.openRequestedMessage("m1", besideList = true)
        assertEquals(listOf<NavKey>(AppKey.Home, AppKey.Message("m1")), keys)
        assertEquals(AppKey.Home, keys.below(AppKey.Message("m1")))
    }

    @Test
    fun `on a wide window a notification closes an open topic too`() {
        val keys = stack(AppKey.Home, AppKey.Topics(), AppKey.Topic("t1"))
        keys.openRequestedMessage("m1", besideList = true)
        assertEquals(listOf<NavKey>(AppKey.Home, AppKey.Message("m1")), keys)
    }

    @Test
    fun `on a wide window a notification takes the place of the message beside the inbox`() {
        val keys = stack(AppKey.Home, AppKey.Message("m1"), AppKey.Settings)
        keys.openRequestedMessage("m2", besideList = true)
        assertEquals(listOf<NavKey>(AppKey.Home, AppKey.Message("m2")), keys)
    }

    @Test
    fun `one screen at a time a notification goes on top and back returns to where it was`() {
        val keys = stack(AppKey.Home, AppKey.Settings)
        keys.openRequestedMessage("m1", besideList = false)
        assertEquals(listOf<NavKey>(AppKey.Home, AppKey.Settings, AppKey.Message("m1")), keys)
    }

    @Test
    fun `a message over anything but the inbox is a screen of its own`() {
        val keys = stack(AppKey.Home, AppKey.Message("m1"), AppKey.Message("m2"))
        assertEquals(AppKey.Message("m1"), keys.below(AppKey.Message("m2")))
        assertEquals(AppKey.Home, keys.below(AppKey.Message("m1")))
        assertNull(keys.below(AppKey.Home))
    }

    @Test
    fun `a message covered by settings stays beside the inbox as it slides away`() {
        val keys = stack(AppKey.Home, AppKey.Message("m1"), AppKey.Settings)
        assertEquals(AppKey.Home, keys.below(AppKey.Message("m1")))
    }

    @Test
    fun `a message replaced beside the inbox keeps its place as it leaves`() {
        val keys = stack(AppKey.Home, AppKey.Message("m1"))
        val below = Below(AppKey.Message("m1"))
        assertEquals(AppKey.Home, below.of(keys))
        keys.openMessage("m2", besideList = true)
        assertEquals(AppKey.Home, below.of(keys))
    }
}
