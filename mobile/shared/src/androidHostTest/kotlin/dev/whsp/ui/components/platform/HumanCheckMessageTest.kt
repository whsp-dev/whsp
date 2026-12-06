package dev.whsp.ui.components.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HumanCheckMessageTest {
    @Test
    fun `a token message passes the check with its token`() {
        assertEquals(HumanCheckEvent.Passed("pass"), humanCheckEventOf("""{"type":"token","token":"pass"}"""))
    }

    @Test
    fun `expired and error messages say so`() {
        assertEquals(HumanCheckEvent.Expired, humanCheckEventOf("""{"type":"expired"}"""))
        assertEquals(HumanCheckEvent.Failed, humanCheckEventOf("""{"type":"error"}"""))
    }

    @Test
    fun `a token message without a token is ignored`() {
        assertNull(humanCheckEventOf("""{"type":"token"}"""))
        assertNull(humanCheckEventOf("""{"type":"token","token":""}"""))
    }

    @Test
    fun `anything that isn't one of the page's messages is ignored`() {
        assertNull(humanCheckEventOf(null))
        assertNull(humanCheckEventOf("not json"))
        assertNull(humanCheckEventOf("""{"token":"pass"}"""))
        assertNull(humanCheckEventOf("""{"type":"other","token":"pass"}"""))
    }

    @Test
    fun `fields the app doesn't know are skipped`() {
        assertEquals(HumanCheckEvent.Passed("pass"), humanCheckEventOf("""{"type":"token","token":"pass","extra":1}"""))
    }
}
