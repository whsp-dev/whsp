package dev.whsp.data

import dev.whsp.client.ErrorCode
import dev.whsp.core.DeviceRegistration
import dev.whsp.core.WebPushKeys
import dev.whsp.core.WhspAccountCrypto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

private const val ROUNDS = 1000
private const val EMAIL = "alice@example.com"
private const val PASSWORD = "correct horse battery staple"

/** A push service that gives [current] as this install's address and counts unregistrations. */
private class FakePush(
    var current: String? = "fcm-1",
    override val platform: String = "android",
    override val deviceName: String = "Pixel 9",
    override val apnsEnvironment: String? = null,
    private val keys: WebPushKeys? = null,
) : PushService {
    val deletions = MutableStateFlow(0)

    override suspend fun pushKeys(): WebPushKeys? = keys

    override suspend fun register(): String? = current

    override suspend fun unregister() {
        deletions.value++
        current = null
    }
}

private class FakeClock(var nowMs: Long = 1_800_000_000_000) : Clock {
    override fun now(): Instant = Instant.fromEpochMilliseconds(nowMs)
}

class PushRegistrarTest {
    private val server = FakeServer()
    private val store = MemorySecretStore()
    private val preferences = MemoryPreferences()
    private val push = FakePush()
    private val clock = FakeClock()
    private val wakeUps = WakeUps()

    /** The app starting: the session restored from the keystore (or signed out), and the registrar following it. */
    private suspend fun CoroutineScope.start(push: PushService = this@PushRegistrarTest.push): Pair<AccountSession, PushRegistrar> {
        val session = AccountSession(server.client, store, preferences, this, iterations = ROUNDS)
        val registrar = PushRegistrar(session, server.client, push, preferences, this, clock, wakeUps)
        session.state.first { it != SessionState.Starting }
        return session to registrar
    }

    private suspend fun AccountSession.openName(id: String, device: DeviceRegistration) =
        WhspAccountCrypto.openDeviceName(checkNotNull(account).vaultDataKey, id, checkNotNull(device.sealedName))

    private suspend fun registeredWith(token: String) = server.devices.first { held -> held.values.any { it.second.pushToken == token } }

    @Test
    fun `signing in registers this phone with its push address`() = runTest {
        val (session) = backgroundScope.start()
        session.signUp(EMAIL, PASSWORD, captchaToken = null)
        val (id, device) = registeredWith("fcm-1").entries.single()
        assertEquals(id, preferences.deviceId)
        assertEquals("android", device.second.platform)
        // The name is sealed with the vault key, bound to this device's id: the server can't read it.
        assertEquals("Pixel 9", session.openName(id, device.second))
        assertEquals(emptyList(), device.second.mutedTopicIds)
        // An Android phone has no push keys and no APNs environment, and its registration carries neither.
        assertNull(device.second.pushKeys)
        assertNull(device.second.apnsEnvironment)
    }

    @Test
    fun `an iphone registers with its push keys and its apns environment`() = runTest {
        val keys = WebPushKeys("public-key", "auth-secret")
        val iphone = FakePush("0a1b2c", platform = "ios", deviceName = "iPhone", apnsEnvironment = "development", keys = keys)
        val (session) = backgroundScope.start(iphone)
        session.signUp(EMAIL, PASSWORD, captchaToken = null)
        val (id, held) = registeredWith("0a1b2c").entries.single()
        val device = held.second
        assertEquals("ios", device.platform)
        assertEquals("iPhone", session.openName(id, device))
        assertEquals(keys, device.pushKeys)
        assertEquals("development", device.apnsEnvironment)
        assertNull(device.webPushKeys)
    }

    @Test
    fun `starting again registers only once a day has passed`() = runTest {
        val (session) = backgroundScope.start()
        session.signUp(EMAIL, PASSWORD, captchaToken = null)
        registeredWith("fcm-1")
        clock.nowMs += 2.hours.inWholeMilliseconds
        val (_, again) = backgroundScope.start()
        // The address FCM gives again on its syncs registers nothing; a new one does at once.
        again.addressSeen("fcm-1")
        again.addressSeen("fcm-2")
        registeredWith("fcm-2")
        // A restart or a repeated address that registered too would make it more than two.
        assertEquals(2, server.registrations.size)
        clock.nowMs += 1.days.inWholeMilliseconds
        push.current = "fcm-3"
        backgroundScope.start()
        registeredWith("fcm-3")
    }

    @Test
    fun `locking ends the registration and unlocking registers again`() = runTest {
        val (session) = backgroundScope.start()
        session.signUp(EMAIL, PASSWORD, captchaToken = null)
        registeredWith("fcm-1")
        session.lock()
        assertTrue(server.devices.value.isEmpty())
        session.signIn(EMAIL, PASSWORD)
        registeredWith("fcm-1")
        assertEquals(2, server.registrations.size)
    }

    @Test
    fun `signing out unregisters from the push service and starting signed out does not`() = runTest {
        val (session) = backgroundScope.start()
        session.signUp(EMAIL, PASSWORD, captchaToken = null)
        registeredWith("fcm-1")
        // Started signed out, then registered: the registrar saw both, and deleted nothing.
        assertEquals(0, push.deletions.value)
        session.signOut()
        server.devices.first { it.isEmpty() }
        push.deletions.first { it == 1 }
    }

    @Test
    fun `a phone over the device cap hears why and the next registration that goes through clears it`() = runTest {
        server.deviceCap = 0
        val (session, registrar) = backgroundScope.start()
        session.signUp(EMAIL, PASSWORD, captchaToken = null)
        val refusal = wakeUps.refusal.filterNotNull().first()
        assertEquals(ErrorCode.DEVICE_LIMIT, refusal.code)
        assertEquals(0, refusal.limit)
        // A device signed out elsewhere makes room: the next try registers, and the reason goes.
        server.deviceCap = 1
        registrar.addressSeen("fcm-2")
        registeredWith("fcm-2")
        wakeUps.refusal.first { it == null }
    }

    @Test
    fun `a place freed for this device registers it again at once`() = runTest {
        server.deviceCap = 1
        val (session) = backgroundScope.start()
        server.addDevice(EMAIL, "elsewhere")
        session.signUp(EMAIL, PASSWORD, captchaToken = null)
        assertEquals(ErrorCode.DEVICE_LIMIT, wakeUps.refusal.filterNotNull().first().code)
        // Replace: the other device goes, and this one is registered without waiting for a new address or the next day.
        server.devices.update { it - "elsewhere" }
        wakeUps.retry()
        registeredWith("fcm-1")
        wakeUps.refusal.first { it == null }
    }
}
