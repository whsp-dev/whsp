package dev.whsp.data

import dev.whsp.client.TopicNames
import dev.whsp.core.TopicKind
import dev.whsp.core.TopicVault
import dev.whsp.core.VaultTopic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * A [Topics] the ViewModel tests drive: the vault and the paused topics set by hand, each change made to it as the real one would, and [fails] thrown
 * instead when set. [hold] keeps the next change waiting until it's completed, to see the screen while it's busy.
 */
class FakeTopics(topics: List<VaultTopic> = emptyList(), version: Int = 1) : Topics {
    override val vault = MutableStateFlow<TopicVault?>(TopicVault(version = version, updatedAtMs = 1, topics = topics))

    /** Which topics the server has paused, set by hand. */
    override val paused = MutableStateFlow(PausedTopics())

    /** Which of the vault's topics the server no longer carries, set by hand. */
    override val gone = MutableStateFlow(emptySet<String>())

    /** Each batch of topics named as maybe gone, and how many times the inbox asked for a check or started over. */
    val suspected = mutableListOf<Set<String>>()
    var checks = 0
    var startsOver = 0

    override fun topicsSuspected(topicIds: Collection<String>) {
        suspected += topicIds.toSet()
    }

    override fun checkTopics(always: Boolean) {
        if (always) startsOver++ else checks++
    }

    var fails: Exception? = null
    var hold: CompletableDeferred<Unit>? = null
    var refreshes = 0
    private var made = 0

    private val held: List<VaultTopic> get() = vault.value?.topics.orEmpty()

    override suspend fun refresh() {
        refreshes++
    }

    /** How many times the paused topics alone were asked for again. */
    var pausedRefreshes = 0

    override suspend fun refreshPaused() {
        pausedRefreshes++
    }

    override suspend fun add(name: String, webhook: Boolean): VaultTopic {
        act()
        TopicNames.problem(held, name)?.let { throw TopicNameRefused(it) }
        val id = "t${++made}"
        val topic = if (webhook) hook(id, name.trim()) else topic(id, name.trim())
        set(held + topic)
        return topic
    }

    override fun webhookUrl(webhookToken: String): String = HOOKS + webhookToken

    private var tokens = 0

    override suspend fun newWebhookUrl(topicId: String) {
        act()
        val token = "whsp_hook_new${++tokens}"
        set(held.map { if (it.topicId == topicId) it.copy(webhookToken = token) else it })
    }

    override suspend fun rename(topicId: String, name: String) {
        act()
        TopicNames.problem(held, name, topicId)?.let { throw TopicNameRefused(it) }
        set(held.map { if (it.topicId == topicId) it.copy(name = name.trim()) else it })
    }

    override suspend fun setMuted(topicId: String, muted: Boolean) {
        act()
        set(held.map { if (it.topicId == topicId) it.copy(muted = muted) else it })
    }

    override suspend fun delete(topicId: String) {
        act()
        set(held.filterNot { it.topicId == topicId })
    }

    /** Each test sent: topic id, title, body, priority and lifetime. */
    val sent = mutableListOf<List<Any?>>()

    override suspend fun send(topicId: String, title: String?, body: String, priority: Int, ttlSeconds: Int) {
        act()
        sent += listOf(topicId, title, body, priority, ttlSeconds)
    }

    private suspend fun act() {
        hold?.await()
        fails?.let { throw it }
    }

    private fun set(topics: List<VaultTopic>) {
        vault.value = vault.value?.copy(topics = topics)
    }

    companion object {
        const val HOOKS = "https://whsp.test/v1/hook/"

        fun topic(id: String, name: String, muted: Boolean = false) =
            VaultTopic(id, name, publicKey = "BPub$id", privateKey = "sec$id", createdAtMs = 1_796_472_000_000L, muted = muted)

        /** A webhook topic, with [token] as its URL's (none when this vault lost it). */
        fun hook(id: String, name: String, token: String? = "whsp_hook_$id") = topic(id, name).copy(kind = TopicKind.WEBHOOK, webhookToken = token)
    }
}
