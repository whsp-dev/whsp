package dev.whsp.ui.devices

import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.core.DeviceRegistration
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.data.AccountDevices
import dev.whsp.data.AccountSession
import dev.whsp.data.FakeServer
import dev.whsp.data.MemoryPreferences
import dev.whsp.data.MemorySecretStore
import dev.whsp.data.SessionState
import dev.whsp.data.WakeUps
import dev.whsp.ui.MainDispatcherRule
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.error_unreachable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

private const val ROUNDS = 1000
private const val EMAIL = "alice@example.com"
private const val DAY = 86_400_000L

/** The device list's screen over the real repository and the in-memory server: what it shows, removing and replacing. */
class DevicesViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val server = FakeServer()
    private val preferences = MemoryPreferences(deviceId = "this-phone")
    private val wakeUps = WakeUps()
    private val clock = object : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(server.nowMs)
    }

    private suspend fun CoroutineScope.signedUp(): Pair<AccountSession, AccountDevices> {
        val session = AccountSession(server.client, MemorySecretStore(), preferences, this, iterations = ROUNDS)
        session.state.first { it != SessionState.Starting }
        session.signUp(EMAIL, "correct horse battery staple", captchaToken = null)
        session.recoveryKeySaved()
        return session to AccountDevices(session, server.client, preferences, wakeUps, this)
    }

    private suspend fun AccountSession.seal(id: String, name: String) = WhspAccountCrypto.sealDeviceName(checkNotNull(account).vaultDataKey, id, name)

    private fun model(devices: AccountDevices) = DevicesViewModel(devices, wakeUps, clock, minBusyMs = 0)

    private suspend fun DevicesViewModel.shown() = uiState.first { it !is DevicesUiState.Loading }

    @Test
    fun `the screen lists the devices with their names opened and the server's limit`() = runTest {
        val (session, devices) = backgroundScope.signedUp()
        server.deviceCap = 3
        server.addDevice(EMAIL, "this-phone", sealedName = session.seal("this-phone", "Pixel 8"))
        server.addDevice(EMAIL, "ff", DeviceRegistration.PLATFORM_WEB, session.seal("ff", "Firefox on macOS"), registeredAtMs = server.nowMs - DAY)
        val state = assertIs<DevicesUiState.Success>(model(devices).shown())
        assertEquals(listOf("Pixel 8", "Firefox on macOS"), state.list.devices.map { it.name })
        assertEquals(3, state.list.max)
        assertEquals(server.nowMs, state.nowMs)
        assertFalse(state.waiting)
    }

    @Test
    fun `with no limit the list is never full`() = runTest {
        val (_, devices) = backgroundScope.signedUp()
        repeat(5) { server.addDevice(EMAIL, "d$it") }
        val state = assertIs<DevicesUiState.Success>(model(devices).shown())
        assertNull(state.list.max)
        assertFalse(state.list.full)
        assertFalse(state.waiting)
    }

    @Test
    fun `a full account this device has no place in waits with the suggestion`() = runTest {
        val (_, devices) = backgroundScope.signedUp()
        server.deviceCap = 2
        server.addDevice(EMAIL, "recent")
        server.addDevice(EMAIL, "idle", registeredAtMs = server.nowMs - 41 * DAY)
        val state = assertIs<DevicesUiState.Success>(model(devices).shown())
        assertTrue(state.waiting)
        assertEquals("idle", state.list.suggestion?.id)
    }

    @Test
    fun `removing a device takes it off the list and signs it out there`() = runTest {
        val (_, devices) = backgroundScope.signedUp()
        val elsewhere = server.addDevice(EMAIL, "lost")
        val model = model(devices)
        model.shown()
        model.onRemove("lost")
        val state = assertIs<DevicesUiState.Success>(
            model.uiState.first {
                (it as? DevicesUiState.Success)?.let { shown ->
                    shown.removing == null &&
                        shown.list.devices.isEmpty()
                } ==
                    true
            },
        )
        assertNull(state.error)
        assertTrue(elsewhere in server.revoked)
    }

    @Test
    fun `replacing frees the place and asks for this device to register`() = runTest {
        val (_, devices) = backgroundScope.signedUp()
        server.deviceCap = 1
        server.addDevice(EMAIL, "idle")
        var retries = 0
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { wakeUps.retries.collect { retries++ } }
        val model = model(devices)
        model.shown()
        model.onReplace("idle")
        model.uiState.first { (it as? DevicesUiState.Success)?.let { shown -> shown.replacing == null && shown.list.devices.isEmpty() } == true }
        testScheduler.runCurrent()
        assertEquals(1, retries)
        assertFalse("idle" in server.devices.value)
    }

    @Test
    fun `a list that can't be read says why and reads again on try again`() = runTest {
        val (_, devices) = backgroundScope.signedUp()
        server.unreachable = true
        val model = model(devices)
        assertEquals(DevicesUiState.Error(UiMessage(Res.string.error_unreachable)), model.shown())
        server.unreachable = false
        model.onRetry()
        assertIs<DevicesUiState.Success>(model.uiState.first { it is DevicesUiState.Success })
    }

    @Test
    fun `a removal that fails says why and keeps the list`() = runTest {
        val (_, devices) = backgroundScope.signedUp()
        server.addDevice(EMAIL, "lost")
        val model = model(devices)
        model.shown()
        server.unreachable = true
        model.onRemove("lost")
        val state = assertIs<DevicesUiState.Success>(model.uiState.first { (it as? DevicesUiState.Success)?.error != null })
        assertEquals(UiMessage(Res.string.error_unreachable), state.error)
        assertEquals(listOf("lost"), state.list.devices.map { it.id })
        assertNull(state.removing)
    }

    @Test
    fun `asking to remove again starts without the last refusal`() = runTest {
        val (_, devices) = backgroundScope.signedUp()
        server.addDevice(EMAIL, "lost")
        val model = model(devices)
        model.shown()
        server.unreachable = true
        model.onRemove("lost")
        model.uiState.first { (it as? DevicesUiState.Success)?.error != null }
        model.onAsk()
        assertNull(assertIs<DevicesUiState.Success>(model.uiState.value).error)
    }

    @Test
    fun `the list is read again when this device's registration is refused`() = runTest {
        val (_, devices) = backgroundScope.signedUp()
        val model = model(devices)
        model.shown()
        server.addDevice(EMAIL, "new")
        wakeUps.refused(ServerRefusal(403, ErrorCode.DEVICE_LIMIT, "too many devices", limit = 1))
        model.uiState.first { (it as? DevicesUiState.Success)?.list?.devices?.size == 1 }
    }
}
