package dev.whsp.client

import dev.whsp.core.MinVersions
import dev.whsp.core.WhspCrypto
import dev.whsp.server.ServerConfig
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * The client names itself on the WebSocket handshakes too, not only on requests: a CLI minimum only refuses a socket that carries
 * the header, since naming none is never refused on a key route, nor on the account socket until all three minimums are set.
 */
class ClientHeaderTest {
    private val cliMinimum = ServerConfig(minVersions = MinVersions(cli = "99.0.0"))

    @Test
    fun `the topic socket's handshake names the client`() = withRelay(config = cliMinimum) { relay ->
        val topicId = WhspCrypto.generateTopicKeyPair().topicId
        // Unnamed, the socket would be refused for the topic no account holds (unknown_topic) instead.
        val refused = assertFailsWith<UpdateRequired> { withTimeout(WAIT_MS) { relay.relay.follow(topicId).toList() } }
        assertEquals(null to relay.server.http, refused.minVersion to refused.server, "the socket's close, not an HTTP answer")
    }

    @Test
    fun `the account socket's handshake names the client`() = withRelay(config = cliMinimum) { relay ->
        // Unnamed, the socket would go on to the token and be refused as invalid_token.
        val refused = assertFailsWith<UpdateRequired> {
            withTimeout(WAIT_MS) { relay.account.follow("whsp_tok_nothing", since = 0).toList() }
        }
        assertEquals(null, refused.minVersion, "the socket's close, not an HTTP answer")
    }
}
