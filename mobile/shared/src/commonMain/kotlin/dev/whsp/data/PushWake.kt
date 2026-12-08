package dev.whsp.data

import dev.whsp.client.ErrorCode
import dev.whsp.client.LogTag
import dev.whsp.client.ServerRefusal
import dev.whsp.client.Unreachable
import dev.whsp.client.WhspLog
import dev.whsp.core.RelayMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * What a push does (docs/MOBILE.md, A6): it carries nothing, so the phone fetches what's new from its cursor (S1), opens it with
 * the vault's keys and posts a notification for each new unread message of an unmuted topic. Notifications come down once their
 * message is read or gone.
 *
 * With the app showing, the account socket has usually brought a message before its push, so the push finds nothing new. Then, if
 * [notifiesLive], what's notified is what the inbox is told of, from the socket or a push's sync alike, and a wake-up posts nothing
 * itself, so one message never posts twice. Left out is a message the reader sees arrive: one an inbox list on screen shows, by its
 * filters and search ([visibility]). On iOS the notification service extension shows every push, so the app never posts one of its own
 * ([notifiesLive] false). Locked, the app has no keys to open anything with, so it posts nothing.
 */
class PushWake(
    private val session: Session,
    private val sync: InboxSource,
    private val notifier: Notifier,
    private val scope: CoroutineScope,
    private val visibility: InboxVisibility,
    private val notifiesLive: Boolean,
) {
    init {
        scope.launch {
            sync.events.collect { event ->
                when (event) {
                    // Apart from the events, so opening them never holds the next one up.
                    is InboxEvent.Added -> if (notifiesLive && sync.foreground) scope.launch { notify(event.messages) }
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
            if (e.code == ErrorCode.UPDATE_REQUIRED) {
                // Too old to be given messages: one notification says to update, in place of theirs.
                log.i { "a wake-up's sync: this version is too old for the server" }
                notifier.showUpdate()
                return
            }
            // A revoked token has locked the app already; the next wake-up or launch tries anything else again.
            log.w(e) { "a wake-up's sync was refused" }
            return
        } catch (e: Unreachable) {
            log.i(e) { "a wake-up's sync: no connection" }
            return
        }
        // In the foreground the sync told the inbox what it added, and that's notified from there.
        if (notifiesLive && sync.foreground) return
        notify(added)
    }

    /** Posts a notification for each of [news] that's unread, of an unmuted topic, and not arriving in an inbox list on screen. */
    private suspend fun notify(news: List<RelayMessage>) {
        if (news.isEmpty() || session.state.value !is SessionState.Unlocked) return
        val known = topics().keys
        // A topic made elsewhere can arrive before the vault that names it.
        if (news.any { it.topicId !in known }) session.refreshVault()
        val topics = topics().filterValues { !it.muted }
        sync.get(news.map { it.id }).filter { !it.read }.forEach { cached ->
            val opened = openMessage(cached, topics)?.takeUnless(visibility::hides) ?: return@forEach
            notifier.show(opened, topics.getValue(opened.topicId).name)
        }
    }

    private companion object {
        val log = WhspLog.logger(LogTag.PUSH)
    }

    private fun topics() = (session.state.value as? SessionState.Unlocked)?.vault?.topics.orEmpty().associateBy { it.topicId }
}
