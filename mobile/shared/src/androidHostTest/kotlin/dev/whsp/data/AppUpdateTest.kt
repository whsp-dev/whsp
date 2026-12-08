package dev.whsp.data

import dev.whsp.client.Unreachable
import dev.whsp.core.MinVersions
import dev.whsp.core.ServerPublicConfig
import dev.whsp.core.TopicVault
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** When the app says to update: the server's minimum for its platform, a refusal for being too old, or a newer vault. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdateTest {
    private val session = FakeSession(FakeSession.unlocked("alice@example.com"))

    private fun minimum(android: String?) {
        session.config = { ServerPublicConfig(minVersions = MinVersions(android = android, ios = "9.0.0")) }
    }

    @Test
    fun `a server minimum above this version asks to update and one it meets doesn't`() = runTest {
        val update = AppUpdate(session, "1.2.1", backgroundScope, platform = "android")
        minimum("1.3.0")
        update.check()
        runCurrent()
        assertEquals(UpdateNeed.Server("1.3.0"), update.need.value)
        minimum("1.2.1")
        update.check()
        runCurrent()
        assertNull(update.need.value)
        minimum(null)
        update.check()
        runCurrent()
        assertNull(update.need.value)
    }

    @Test
    fun `the update mark keeps what the server last said until this version is current`() = runTest {
        val kept = mutableListOf<String?>()
        val update = AppUpdate(session, "1.2.1", backgroundScope, platform = "android", mark = { kept += it })
        minimum("1.3.0")
        update.check()
        update.refused("1.4.0")
        session.config = { throw Unreachable("http://whsp.test", "connection refused") }
        update.check()
        minimum("1.2.0")
        update.check()
        assertEquals(listOf("1.3.0", "1.4.0", null), kept)
    }

    @Test
    fun `a server that can't be asked changes nothing`() = runTest {
        val update = AppUpdate(session, "1.2.1", backgroundScope, platform = "android")
        minimum("1.3.0")
        update.check()
        runCurrent()
        session.config = { throw Unreachable("http://whsp.test", "connection refused") }
        update.check()
        runCurrent()
        assertEquals(UpdateNeed.Server("1.3.0"), update.need.value)
    }

    @Test
    fun `a vault a newer whsp saved asks to update`() = runTest {
        val update = AppUpdate(session, "1.2.1", backgroundScope, platform = "android")
        runCurrent()
        assertNull(update.need.value)
        session.state.value = SessionState.Unlocked("acct_test", "alice@example.com", TopicVault(version = 99, updatedAtMs = 0, topics = emptyList()))
        runCurrent()
        assertEquals(UpdateNeed.NewerVault, update.need.value)
    }

    @Test
    fun `a refusal for being too old on any request opens the update and the caller still reads it`() = runTest {
        val update = AppUpdate(session, "1.2.1", backgroundScope, platform = "android")
        val refusal = """{"error":"update_required","message":"too old","platform":"android","min_version":"1.3.0"}"""
        val http = HttpClient(MockEngine { respond(refusal, HttpStatusCode.fromValue(426)) }).reportUpdateRequired { update }
        val answer = http.get("http://whsp.test/v1/account/vault")
        assertEquals(refusal, answer.bodyAsText())
        runCurrent()
        assertEquals(UpdateNeed.Server("1.3.0"), update.need.value)
    }

    @Test
    fun `a refusal without a minimum asks the server for it`() = runTest {
        val update = AppUpdate(session, "1.2.1", backgroundScope, platform = "android")
        minimum("1.4.0")
        update.refused(null)
        runCurrent()
        assertEquals(UpdateNeed.Server("1.4.0"), update.need.value)
    }
}
