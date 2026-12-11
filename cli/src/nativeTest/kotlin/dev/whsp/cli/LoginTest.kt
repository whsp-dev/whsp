package dev.whsp.cli

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LoginTest {
    private fun args(vararg given: String) = Args.parse(given.toList(), options = Login.OPTIONS, flags = Login.FLAGS)

    @Test
    fun `the pairing url carries the code in the query and the key and name in the fragment`() {
        val url = Login.pairingUrl("https://whsp.example.com", "ABCD-EFGH", "whsp_pair_pub_key", "build-box")
        assertEquals("https://whsp.example.com/app/pair?code=ABCD-EFGH#pub=whsp_pair_pub_key&name=build-box", url)
    }

    @Test
    fun `a name with characters a url gives meaning to stays one name`() {
        // web/src/lib/app/pairing.test.ts reads this same fragment back to the same name.
        val url = Login.pairingUrl("https://whsp.example.com", "ABCD-EFGH", "whsp_pair_pub_key", "a&b #c+d% é")
        assertEquals("https://whsp.example.com/app/pair?code=ABCD-EFGH#pub=whsp_pair_pub_key&name=a%26b%20%23c%2Bd%25%20%C3%A9", url)
    }

    @Test
    fun `the name is the given one without control characters`() {
        assertEquals("ci box", Login.deviceName(args("--name", " ci\u0007 box "), "host"))
        assertEquals("工".repeat(64), Login.deviceName(args("--name", "工".repeat(64)), "host"))
    }

    @Test
    fun `a name that is empty or too long is refused`() {
        assertEquals("--name needs a name for this device", assertFailsWith<UsageException> { Login.deviceName(args("--name", " \u0007 "), "host") }.message)
        assertEquals("--name takes at most 64 characters", assertFailsWith<UsageException> { Login.deviceName(args("--name", "x".repeat(65)), "host") }.message)
    }

    @Test
    fun `without a name it is the host name cut to fit or whsp-cli`() {
        assertEquals("build-box", Login.deviceName(args(), " build-box\n"))
        assertEquals("h".repeat(64), Login.deviceName(args(), "h".repeat(80)))
        assertEquals("whsp-cli", Login.deviceName(args(), "\u0007"))
    }
}
