package dev.whsp.ui.inbox

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NotificationAskTest {
    @Test
    fun `no card while notifications are on or unchecked or before the system has asked`() {
        assertNull(notificationAsk(enabled = true, asked = true, hidden = false, rationale = false))
        assertNull(notificationAsk(enabled = null, asked = true, hidden = false, rationale = false))
        assertNull(notificationAsk(enabled = null, asked = true, hidden = false, rationale = true))
        assertNull(notificationAsk(enabled = false, asked = false, hidden = false, rationale = false))
    }

    @Test
    fun `not now hides the card`() {
        assertNull(notificationAsk(enabled = false, asked = true, hidden = true, rationale = true))
    }

    @Test
    fun `after a refusal the card asks again while the system will and then points to settings`() {
        assertEquals(NotificationAsk.Ask, notificationAsk(enabled = false, asked = true, hidden = false, rationale = true))
        assertEquals(NotificationAsk.Settings, notificationAsk(enabled = false, asked = true, hidden = false, rationale = false))
    }
}
