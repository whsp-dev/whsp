package dev.whsp.client

import dev.whsp.core.DeviceRegistration
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspProtocol
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Registering and removing a phone for push wake-ups against a real server, as the app does it. */
class DevicesTest {
    private fun registration(pushToken: String, muted: List<String> = emptyList()) =
        DeviceRegistration(platform = DeviceRegistration.PLATFORM_ANDROID, pushToken = pushToken, mutedTopicIds = muted)

    /** The push tokens and muted topics of the account [token] signs in, as the server holds them. */
    private fun TestRelay.devicesOf(token: String) =
        services.devices.targets(services.auth.authenticate("Bearer $token").accountId).associate { it.pushToken to it.mutedTopicIds }

    @Test
    fun `a device registers once and again with a new token and muted topics`() = withRelay { relay ->
        val token = relay.signUp()
        val topic = relay.topic(token)
        val deviceId = AccountClient.newDeviceId()
        assertTrue(relay.account.registerDevice(token, deviceId, registration("push-1")))
        assertFalse(relay.account.registerDevice(token, deviceId, registration("push-2", muted = listOf(topic))))
        assertEquals(mapOf("push-2" to setOf(topic)), relay.devicesOf(token))
    }

    @Test
    fun `a device is removed once and signing out removes it too`() = withRelay { relay ->
        val token = relay.signUp()
        val deviceId = AccountClient.newDeviceId()
        relay.account.registerDevice(token, deviceId, registration("push-1"))
        assertTrue(relay.account.removeDevice(token, deviceId))
        assertFalse(relay.account.removeDevice(token, deviceId))

        relay.account.registerDevice(token, deviceId, registration("push-1"))
        val accountId = relay.services.auth.authenticate("Bearer $token").accountId
        relay.account.logout(token)
        assertEquals(emptyList(), relay.services.devices.targets(accountId))
    }

    @Test
    fun `the device list reads back its sealed names and the cap`() = withRelay { relay ->
        val token = relay.signUp()
        val vaultDataKey = WhspAccountCrypto.generateVaultDataKey()
        val deviceId = AccountClient.newDeviceId()
        val sealed = WhspAccountCrypto.sealDeviceName(vaultDataKey, deviceId, "Pixel 9")
        relay.account.registerDevice(token, deviceId, registration("push-1").copy(sealedName = sealed))
        val list = relay.account.devices(token)
        assertEquals(WhspProtocol.MAX_DEVICES_PER_ACCOUNT, list.maxDeviceCount)
        val device = list.devices.single()
        assertEquals(deviceId, device.id)
        assertEquals("Pixel 9", WhspAccountCrypto.openDeviceName(vaultDataKey, device.id, device.sealedName.orEmpty()))
    }

    @Test
    fun `another account's device is not found`() = withRelay { relay ->
        val ada = relay.signUp()
        val grace = relay.signUp()
        val deviceId = AccountClient.newDeviceId()
        relay.account.registerDevice(ada, deviceId, registration("push-ada"))
        assertFalse(relay.account.removeDevice(grace, deviceId))
        assertEquals(setOf("push-ada"), relay.devicesOf(ada).keys)
    }

    @Test
    fun `a registration the server refuses says why`() = withRelay { relay ->
        val token = relay.signUp()
        val refusal = assertFailsWith<ServerRefusal> { relay.account.registerDevice(token, "short", registration("push-1")) }
        assertEquals(400, refusal.status)
        assertEquals(ErrorCode.BAD_DEVICE, refusal.code)
        val expired = assertFailsWith<ServerRefusal> { relay.account.registerDevice("whsp_tok_gone", AccountClient.newDeviceId(), registration("push-1")) }
        assertEquals(ErrorCode.INVALID_TOKEN, expired.code)
    }

    @Test
    fun `new device ids are random and fit what the server takes`() {
        val id = AccountClient.newDeviceId()
        assertTrue(Regex("^[0-9a-f]{32}$").matches(id))
        assertNotEquals(id, AccountClient.newDeviceId())
    }
}
