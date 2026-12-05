package dev.whsp.cli

import dev.whsp.server.Clock
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `login`, `whoami` and `logout` against a real whsp server with the test playing the browser. */
class AccountEndToEndTest {
    /** A browser that hands the page `whsp login` opens to the test. */
    private class FakeBrowser : Browser {
        val opened = CompletableDeferred<String>()

        override fun open(url: String) {
            opened.complete(url)
        }
    }

    private fun configEnv(dir: String) = mapOf("XDG_CONFIG_HOME" to dir)

    /** Runs `whsp login` and approves it from [web]; the CLI's run. */
    private suspend fun login(http: HttpClient, server: String, dir: String, web: WebAccount, vararg extra: String): CliRun = coroutineScope {
        val browser = FakeBrowser()
        val run = async {
            runCli(http, "login", "--server", server, *extra, env = configEnv(dir), browser = browser, sleep = { delay(10) })
        }
        web.approve(withTimeout(10_000) { browser.opened.await() })
        withTimeout(10_000) { run.await() }
    }

    @Test
    fun `login through a browser approval writes a private session that whoami shows without its secrets`() = withRelay { http, relay ->
        withTempDir { dir ->
            val web = WebAccount.signUp(http, relay.url)
            val run = login(http, relay.url, dir, web, "--name", "ci box")
            assertEquals(ExitCode.OK, run.code, run.err.joinToString("\n"))
            assertEquals(listOf("Signed in as alice@example.com on ${relay.url} (0 topics)"), run.out)
            assertTrue(run.err.any { it.trim().startsWith("${relay.url}/app/pair?code=") }, run.err.joinToString("\n"))

            assertEquals("700".toInt(8), modeOf("$dir/whsp"))
            assertEquals("600".toInt(8), modeOf("$dir/whsp/session.json"))
            val session = cliJson.decodeFromString<Session>(readText("$dir/whsp/session.json"))
            assertEquals(web.accountId, session.accountId)
            assertEquals("ci box", session.deviceName)

            val whoami = runCli(http, "whoami", env = configEnv(dir))
            assertEquals(listOf("email   alice@example.com", "server  ${relay.url}", "device  ci box"), whoami.out)
            val printed = (run.out + run.err + whoami.out + whoami.err).joinToString("\n")
            assertFalse(printed.contains(session.token))
            assertFalse(printed.contains(session.vaultDataKey))
        }
    }

    @Test
    fun `login refuses while a session is already there`() = withRelay { http, relay ->
        withTempDir { dir ->
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            val again = runCli(http, "login", "--server", relay.url, env = configEnv(dir))
            assertEquals(ExitCode.REFUSED, again.code)
            assertTrue(again.err.single().contains("run 'whsp logout' first"), again.err.single())
        }
    }

    @Test
    fun `a pairing nobody approves expires and login says to start again`() {
        var offsetMs = 0L
        withRelay(clock = { Clock.System.nowMs() + offsetMs }) { http, relay ->
            withTempDir { dir ->
                val browser = FakeBrowser()
                val run = coroutineScope {
                    val login = async { runCli(http, "login", "--server", relay.url, env = configEnv(dir), browser = browser, sleep = { delay(10) }) }
                    withTimeout(10_000) { browser.opened.await() }
                    offsetMs = 11 * 60_000L
                    withTimeout(10_000) { login.await() }
                }
                assertEquals(ExitCode.REFUSED, run.code)
                assertTrue(run.err.last().contains("expired before it was approved"), run.err.last())
                assertNull(modeOf("$dir/whsp/session.json"))
            }
        }
    }

    @Test
    fun `logout revokes the token on the server and deletes the session`() = withRelay { http, relay ->
        withTempDir { dir ->
            val env = configEnv(dir)
            val web = WebAccount.signUp(http, relay.url)
            assertEquals(ExitCode.OK, login(http, relay.url, dir, web).code)
            val token = cliJson.decodeFromString<Session>(readText("$dir/whsp/session.json")).token

            val run = runCli(http, "logout", env = env)
            assertEquals(ExitCode.OK, run.code, run.err.joinToString("\n"))
            assertEquals(listOf("Signed out of ${relay.url}"), run.out)
            assertNull(modeOf("$dir/whsp/session.json"))
            val revoked = http.get("${relay.url}/v1/account/vault") { header(HttpHeaders.Authorization, "Bearer $token") }
            assertEquals(401, revoked.status.value)

            assertEquals(ExitCode.REFUSED, runCli(http, "whoami", env = env).code)
            assertEquals(listOf("whsp: not signed in"), runCli(http, "logout", env = env).err)
        }
    }
}
