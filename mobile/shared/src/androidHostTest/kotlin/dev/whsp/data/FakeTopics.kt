package dev.whsp.data

import dev.whsp.client.TopicNames
import dev.whsp.core.TopicVault
import dev.whsp.core.VaultTopic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * A [Topics] the ViewModel tests drive: the vault set by hand, each change made to it as the real one would, and [fails] thrown
 * instead when set. [hold] keeps the next change waiting until it's completed, to see the screen while it's busy.
 */
class FakeTopics(topics: List<VaultTopic> = emptyList(), version: Int = 1) : Topics {
    override val vault = MutableStateFlow<TopicVault?>(TopicVault(version = version, updatedAtMs = 1, topics = topics))

    var fails: Exception? = null
    var hold: CompletableDeferred<Unit>? = null
    var refreshes = 0
    private var made = 0

    private val held: List<VaultTopic> get() = vault.value?.topics.orEmpty()

    override suspend fun refresh() {
        refreshes++
    }

    override suspend fun add(name: String): VaultTopic {
        act()
        TopicNames.problem(held, name)?.let { throw TopicNameRefused(it) }
        val topic = topic("t${++made}", name.trim())
        set(held + topic)
        return topic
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

    /** Each test sent: topic id, title, body and priority. */
    val sent = mutableListOf<List<Any?>>()

    override suspend fun send(topicId: String, title: String?, body: String, priority: Int) {
        act()
        sent += listOf(topicId, title, body, priority)
    }

    private suspend fun act() {
        hold?.await()
        fails?.let { throw it }
    }

    private fun set(topics: List<VaultTopic>) {
        vault.value = vault.value?.copy(topics = topics)
    }

    companion object {
        fun topic(id: String, name: String, muted: Boolean = false) =
            VaultTopic(id, name, publicKey = "BPub$id", privateKey = "sec$id", createdAtMs = 1_796_472_000_000L, muted = muted)
    }
}
