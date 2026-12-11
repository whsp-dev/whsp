package dev.whsp.client

import dev.whsp.core.MinVersions
import dev.whsp.core.WhspCrypto
import dev.whsp.server.ServerConfig
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** Following one topic by its id, against a real whsp server. */
class TopicSocketTest {
    // Many times over, on a new client each time, as each `whsp sub` is: Darwin's engine lost the close frame now and then while its
    // callbacks could run side by side ([whspHttpClient]).
    @Test
    fun `a client under the server's minimum is refused as update_required every time`() = withRelay(
        config = ServerConfig(minVersions = MinVersions(android = "99.0.0", ios = "99.0.0", cli = "99.0.0", bridge = "99.0.0")),
    ) { relay ->
        val topicId = WhspCrypto.generateTopicKeyPair().topicId
        repeat(REPEATS) {
            whspHttpClient(TEST_CLIENT).use { http ->
                assertFailsWith<UpdateRequired>("try $it") {
                    withTimeout(WAIT_MS) { RelayClient(http, relay.server).follow(topicId).toList() }
                }
            }
        }
    }

    private companion object {
        const val REPEATS = 100
    }
}
