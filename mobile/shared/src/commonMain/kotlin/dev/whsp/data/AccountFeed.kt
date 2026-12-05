package dev.whsp.data

import dev.whsp.client.AccountClient
import dev.whsp.client.AccountEvent
import dev.whsp.client.RelayClient
import dev.whsp.core.MessagePage
import dev.whsp.core.SyncPage
import kotlinx.coroutines.flow.Flow

/**
 * The three ways the server tells an account what it holds (docs/PROTOCOL.md §3): the delta since a cursor, history a page at a
 * time, and the account socket; and the one change the inbox makes, deleting a message. [AccountClient] and [RelayClient] in the
 * app; the tests give their own, since a fake engine has no WebSocket.
 */
interface AccountFeed {
    fun sync(token: String, since: Long): Flow<SyncPage>

    suspend fun history(token: String, before: Long?, limit: Int, filter: CacheFilter): MessagePage

    fun follow(token: String, since: Long): Flow<AccountEvent>

    /** Deletes a message the account holds; false when the server no longer has it. */
    suspend fun delete(token: String, topicId: String, messageId: String): Boolean
}

/** [AccountFeed] on the server through [client] and [relay]. */
class ClientFeed(private val client: AccountClient, private val relay: RelayClient) : AccountFeed {
    override fun sync(token: String, since: Long): Flow<SyncPage> = client.sync(token, since)

    override suspend fun history(token: String, before: Long?, limit: Int, filter: CacheFilter): MessagePage =
        client.history(token, before, limit, filter.topic, filter.minPriority.takeIf { it > 1 })

    override fun follow(token: String, since: Long): Flow<AccountEvent> = client.follow(token, since)

    override suspend fun delete(token: String, topicId: String, messageId: String): Boolean = relay.delete(topicId, messageId, token)
}
