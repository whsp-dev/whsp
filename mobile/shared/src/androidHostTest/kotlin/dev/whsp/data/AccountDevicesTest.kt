package dev.whsp.data

import dev.whsp.client.ServerRefusal
import dev.whsp.core.DeviceRegistration
import dev.whsp.core.WhspAccountCrypto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val ROUNDS = 1000
private const val EMAIL = "alice@example.com"
private const val DAY = 86_400_000L

/** The device list over a real [AccountSession] and the in-memory server: names opened here, this device first, removal signing out. */
class AccountDevicesTest {
    private val server = FakeServer()
    private val preferences = MemoryPreferences(deviceId = "this-phone")
    private val wakeUps = WakeUps()

    private suspend fun CoroutineScope.signedUp(): Pair<AccountSession, AccountDevices> {
        val session = AccountSession(server.client, MemorySecretStore(), preferences, this, iterations = ROUNDS)
        session.state.first { it != SessionState.Starting }
        session.signUp(EMAIL, "correct horse battery staple", captchaToken = null)
        session.recoveryKeySaved()
        return session to AccountDevices(session, server.client, preferences, wakeUps, this)
    }

    private suspend fun AccountSession.seal(id: String, name: String) = WhspAccountCrypto.sealDeviceName(checkNotNull(account).vaultDataKey, id, name)

    @Test
    fun `the list opens each name here and puts this device first`() = runTest {
        val (session, devices) = backgroundScope.signedUp()
        server.addDevice(EMAIL, "this-phone", sealedName = session.seal("this-phone", "Pixel 8"), registeredAtMs = server.nowMs - 3 * DAY)
        server.addDevice(EMAIL, "browser", DeviceRegistration.PLATFORM_WEB, session.seal("browser", "Firefox on macOS"))
        server.deviceCap = 3
        val list = devices.refresh()
        assertEquals(listOf("Pixel 8", "Firefox on macOS"), list.devices.map { it.name })
        assertTrue(list.devices.first().thisDevice)
        assertTrue(list.devices.last().browser)
        assertEquals(3, list.max)
        assertTrue(list.holdsPlace)
        assertFalse(list.full)
        assertEquals(list, devices.list.value)
    }

    @Test
    fun `the list is read as the account unlocks and forgotten as it locks`() = runTest {
        val (session, devices) = backgroundScope.signedUp()
        server.addDevice(EMAIL, "this-phone")
        session.lock()
        assertNull(devices.list.first { it == null })
        session.signIn(EMAIL, "correct horse battery staple")
        assertEquals(listOf("this-phone"), devices.list.first { it != null }?.devices?.map { it.id })
    }

    @Test
    fun `a name sealed for another device or with none is unnamed`() = runTest {
        val (session, devices) = backgroundScope.signedUp()
        // The server moved one device's sealed name onto another: the associated data won't match.
        server.addDevice(EMAIL, "moved", sealedName = session.seal("elsewhere", "Pixel 8"))
        server.addDevice(EMAIL, "nameless")
        val list = devices.refresh()
        assertEquals(listOf(null, null), list.devices.map { it.name })
        assertNull(list.max)
        assertFalse(list.full)
    }

    @Test
    fun `the suggestion is the other device active the longest ago and never this one`() = runTest {
        val (_, devices) = backgroundScope.signedUp()
        server.addDevice(EMAIL, "this-phone", registeredAtMs = server.nowMs - 90 * DAY)
        server.addDevice(EMAIL, "recent", registeredAtMs = server.nowMs - DAY)
        server.addDevice(EMAIL, "old", createdAtMs = server.nowMs - 50 * DAY, registeredAtMs = server.nowMs - 40 * DAY)
        server.addDevice(EMAIL, "older-added", createdAtMs = server.nowMs - 60 * DAY, registeredAtMs = server.nowMs - 40 * DAY)
        assertEquals("older-added", devices.refresh().suggestion?.id)
    }

    @Test
    fun `removing another device signs it out there`() = runTest {
        val (_, devices) = backgroundScope.signedUp()
        val elsewhere = server.addDevice(EMAIL, "lost")
        devices.refresh()
        devices.remove("lost")
        assertEquals(emptyList(), devices.list.value?.devices)
        assertTrue(elsewhere in server.revoked)
        assertFalse("lost" in server.devices.value)
    }

    @Test
    fun `replacing a device removes it and asks for this one to register again`() = runTest {
        val (_, devices) = backgroundScope.signedUp()
        server.addDevice(EMAIL, "lost")
        var retries = 0
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { wakeUps.retries.collect { retries++ } }
        devices.replace("lost")
        testScheduler.runCurrent()
        assertFalse("lost" in server.devices.value)
        assertEquals(1, retries)
    }

    @Test
    fun `a session the server no longer takes locks the app`() = runTest {
        val (session, devices) = backgroundScope.signedUp()
        server.revokeAll()
        assertFailsWith<ServerRefusal> { devices.refresh() }
        assertIs<SessionState.Locked>(session.state.value)
    }
}
