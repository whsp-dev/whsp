package dev.whsp.data

import dev.whsp.client.LogTag
import dev.whsp.client.ServerRefusal
import dev.whsp.client.Unreachable
import dev.whsp.client.WhspLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * What a push does (docs/MOBILE.md, A6): it carries nothing, so the phone fetches what's new from its cursor (S1), opens it with
 * the vault's keys and posts a notification for each new unread message of an unmuted topic. Nothing is posted while the app is
 * showing: the inbox has them. Notifications come down once their message is read or gone.
 */
class PushWake(private val session: Session, private val sync: InboxSource, private val notifier: Notifier, scope: CoroutineScope) {
    init {
        scope.launch {
            sync.events.collect { event ->
                when (event) {
                    is InboxEvent.Read -> notifier.cancel(event.ids)
                    is InboxEvent.Removed -> notifier.cancel(event.ids)
                    else -> Unit
                }
            }
        }
    }

    /** Handles one wake-up: syncs, then notifies. Without an open account (locked, signed out) there's nothing to open it with. */
    suspend fun wake() {
        if (session.state.first { it != SessionState.Starting } !is SessionState.Unlocked) return
        val added = try {
            sync.refresh()
        } catch (e: ServerRefusal) {
            // A revoked token has locked the app already; the next wake-up or launch tries anything else again.
            log.w(e) { "a wake-up's sync was refused" }
            return
        } catch (e: Unreachable) {
            log.i(e) { "a wake-up's sync: no connection" }
            return
        }
        if (added.isEmpty() || sync.foreground) return
        val known = topics().keys
        // A topic made elsewhere can arrive before the vault that names it.
        if (added.any { it.topicId !in known }) session.refreshVault()
        val topics = topics().filterValues { !it.muted }
        sync.get(added.map { it.id }).filter { !it.read }.forEach { cached ->
            val opened = openMessage(cached, topics) ?: return@forEach
            notifier.show(opened, topics.getValue(opened.topicId).name)
        }
    }

    private companion object {
        val log = WhspLog.logger(LogTag.PUSH)
    }

    private fun topics() = (session.state.value as? SessionState.Unlocked)?.vault?.topics.orEmpty().associateBy { it.topicId }
}
