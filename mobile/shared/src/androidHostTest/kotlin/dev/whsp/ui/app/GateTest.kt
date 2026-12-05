package dev.whsp.ui.app

import dev.whsp.data.FakeSession
import dev.whsp.data.SessionState
import kotlin.test.Test
import kotlin.test.assertEquals

class GateTest {
    @Test
    fun `each session state opens its part of the app`() {
        assertEquals(Gate.Starting, SessionState.Starting.gate())
        assertEquals(Gate.SignedOut, SessionState.SignedOut().gate())
        assertEquals(Gate.SignedOut, SessionState.Locked("alice@example.com").gate())
        assertEquals(Gate.Recovery, FakeSession.unlocked("alice@example.com", recoveryKey = "whsp_rec_x").gate())
        assertEquals(Gate.SignedIn, FakeSession.unlocked("alice@example.com").gate())
    }
}
