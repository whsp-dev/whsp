package dev.whsp.data

import dev.whsp.client.AccountClient
import dev.whsp.client.AccountEvent
import dev.whsp.core.MessagePage
import dev.whsp.core.SyncPage
import kotlinx.coroutines.flow.Flow

/**
 * The three ways the server tells an account what it holds (docs/PROTOCOL.md §3): the delta since a cursor, history a page at a
 * time, and the account socket. [AccountClient] in the app; the tests give their own, since a fake engine has no WebSocket.
 */
interface AccountFeed {
    fun sync(token: String, since: Long): Flow<SyncPage>

    suspend fun history(token: String, before: Long?, limit: Int, filter: CacheFilter): MessagePage

    fun follow(token: String, since: Long): Flow<AccountEvent>
}

/** [AccountFeed] on the server through [client]. */
class ClientFeed(private val client: AccountClient) : AccountFeed {
    override fun sync(token: String, since: Long): Flow<SyncPage> = client.sync(token, since)

    override suspend fun history(token: String, before: Long?, limit: Int, filter: CacheFilter): MessagePage =
        client.history(token, before, limit, filter.topic, filter.minPriority.takeIf { it > 1 })

    override fun follow(token: String, since: Long): Flow<AccountEvent> = client.follow(token, since)
}
